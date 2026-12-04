package org.warp.midito3d.printers;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Bambu Lab P1S music printer.
 *
 * <p>The P1S is a CoreXY machine: there is no "X motor" and "Y motor". Two motors
 * (A and B) drive the belts and the toolhead position is a combination of both:</p>
 * <pre>
 *   A = X + Y        X = (A + B) / 2
 *   B = X - Y        Y = (A - B) / 2
 * </pre>
 * <p>Each musical voice is assigned to one physical motor (voice 0 -> motor A, voice 1 -> motor B).
 * For every note segment the wanted belt speeds of A and B are converted into a single
 * cartesian X/Y move whose feedrate makes the firmware step motor A and motor B at exactly
 * the requested rates, so two notes can sound simultaneously.</p>
 *
 * <p>Only X/Y are used to make music: no Z music, no extruder, no heating, no buzzer
 * (M300 / M1006 are never emitted).</p>
 */
public class PrinterBambuP1S implements Printer {

	/** Physical P1S bed size (mm). Used only for validation of hard limits. */
	public static final double P1S_BED_SIZE = 256d;
	/** P1S maximum toolhead speed (mm/s) from the official specification. */
	public static final double P1S_MAX_SPEED = 500d;
	/** P1S maximum acceleration (mm/s^2) from the official specification. */
	public static final double P1S_MAX_ACCELERATION = 20000d;
	/** Notes shorter than this are hard to hear and may be smoothed by the planner. */
	public static final double SHORT_SEGMENT_SECONDS = 0.004d;

	public static final String MUSIC_START_MARKER = "; MIDI23D_MUSIC_START";
	public static final String MUSIC_END_MARKER = "; MIDI23D_MUSIC_END";

	public static class Config {
		/** Allowed toolhead area, absolute machine coordinates (mm). */
		public double minX = 28, maxX = 228, minY = 28, maxY = 228;
		/** Absolute Z height after homing (mm). On the P1S the bed moves down. */
		public double zClearance = 10;
		/** Acceleration used during playback (mm/s^2). */
		public double acceleration = 5000;
		/** Maximum cartesian speed of a musical move (mm/s). Faster notes are folded down by octaves. */
		public double maxSpeed = 300;
		/** Positioning speed (mm/s) for the non-musical move to the start point. */
		public double travelSpeed = 100;
		/**
		 * Notes / rests shorter than this (seconds) are merged into the previous one: they are
		 * MIDI quantization artifacts, too short for the motors to produce a recognizable pitch.
		 */
		public double minSegment = 0.010;
		/**
		 * Louder motors: restore Bambu's default X/Y motor current (a previous job's end G-code
		 * leaves it lowered) and turn off the motor "cog noise reduction".
		 */
		public boolean loudMode = true;
		/** Clear notes: a short silence between back-to-back notes, taken out of the second note. */
		public boolean clearNotes = false;

		public Config copy() {
			Config c = new Config();
			c.minX = minX; c.maxX = maxX; c.minY = minY; c.maxY = maxY;
			c.zClearance = zClearance; c.acceleration = acceleration;
			c.maxSpeed = maxSpeed; c.travelSpeed = travelSpeed;
			c.minSegment = minSegment;
			c.loudMode = loudMode;
			c.clearNotes = clearNotes;
			return c;
		}

		public void resetToDefaults() {
			Config d = new Config();
			minX = d.minX; maxX = d.maxX; minY = d.minY; maxY = d.maxY;
			zClearance = d.zClearance; acceleration = d.acceleration;
			maxSpeed = d.maxSpeed; travelSpeed = d.travelSpeed;
			minSegment = d.minSegment;
			loudMode = d.loudMode;
			clearNotes = d.clearNotes;
		}

		/** @return configuration problems; empty when the configuration is usable */
		public List<String> check() {
			List<String> errors = new ArrayList<>();
			if (minX < 0 || maxX > P1S_BED_SIZE || minY < 0 || maxY > P1S_BED_SIZE) {
				errors.add(String.format(Locale.US, "Boundaries must stay inside the 0-%.0f mm P1S bed", P1S_BED_SIZE));
			}
			if (maxX - minX < 20 || maxY - minY < 20) {
				errors.add("Movement area must be at least 20 x 20 mm");
			}
			if (zClearance < 1 || zClearance > 200) {
				errors.add("Z clearance must be between 1 and 200 mm");
			}
			if (acceleration <= 0 || acceleration > P1S_MAX_ACCELERATION) {
				errors.add(String.format(Locale.US, "Acceleration must be between 1 and %.0f mm/s²", P1S_MAX_ACCELERATION));
			}
			if (maxSpeed <= 0 || maxSpeed > P1S_MAX_SPEED) {
				errors.add(String.format(Locale.US, "Max speed must be between 1 and %.0f mm/s", P1S_MAX_SPEED));
			}
			return errors;
		}
	}

	/** Statistics gathered while generating, used for the GUI estimate and validation. */
	public static class Report {
		public double totalDuration;
		public double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
		public double maxSpeed;
		public double shortestMove = Double.MAX_VALUE;
		public int moves, waits, directionChanges, foldedNotes, shortMoves, repositions;
		public final List<String> warnings = new ArrayList<>();
		public final List<String> errors = new ArrayList<>();

		public boolean isOk() {
			return errors.isEmpty();
		}

		public String summary() {
			StringBuilder sb = new StringBuilder();
			sb.append(String.format(Locale.US, "Duration %s", formatDuration(totalDuration)));
			if (moves > 0) {
				sb.append(String.format(Locale.US, ", X %.1f-%.1f, Y %.1f-%.1f mm, max %.1f mm/s, %d moves",
						minX, maxX, minY, maxY, maxSpeed, moves));
			}
			return sb.toString();
		}
	}

	private final Motor motorA;
	private final Motor motorB;
	private final Config config;
	private final Report report = new Report();

	private double x, y;
	private int dirA = 1, dirB = 1;
	private double totalDuration = 0;
	private double elapsed = 0;
	private int lastPercent = -1;
	private int lastRemaining = -1;
	private boolean lastWasNote = false;

	/**
	 * @param motorA belt motor A. Its steps/mm is the firmware X steps/mm.
	 * @param motorB belt motor B. Its steps/mm is the firmware Y steps/mm.
	 */
	public PrinterBambuP1S(Motor motorA, Motor motorB, Config config) {
		this.motorA = motorA;
		this.motorB = motorB;
		this.config = config.copy();
		List<String> problems = this.config.check();
		if (!problems.isEmpty()) {
			throw new IllegalArgumentException(String.join("; ", problems));
		}
		this.x = centerX();
		this.y = centerY();
	}

	public Report getReport() {
		return report;
	}

	public Config getConfig() {
		return config.copy();
	}

	private double centerX() {
		return round4((config.minX + config.maxX) / 2d);
	}

	private double centerY() {
		return round4((config.minY + config.maxY) / 2d);
	}

	@Override
	public int getMotorsCount() {
		return 2;
	}

	@Override
	public double getMinimumSegmentDuration() {
		return config.minSegment;
	}

	@Override
	public void setTotalDuration(double seconds) {
		this.totalDuration = Math.max(0, seconds);
		report.totalDuration = this.totalDuration;
	}

	@Override
	public void initialize(GCodeOutput po) throws IOException {
		x = centerX();
		y = centerY();
		elapsed = 0;
		lastWasNote = false;
		lastPercent = 0;
		lastRemaining = remainingMinutes();
		po.writeLine("; HEADER_BLOCK_START");
		po.writeLine("; Generated by Midi23D for Bambu Lab P1S (CoreXY, X/Y motors only)");
		po.writeLine("; total estimated time: " + formatDuration(totalDuration) + " (+ homing)");
		po.writeLine("; total layer number: 1");
		po.writeLine("; HEADER_BLOCK_END");
		po.writeLine(String.format(Locale.US, "; motor A (X steps/mm) = %.4f, motor B (Y steps/mm) = %.4f", motorA.getStepsPerMillimeter(), motorB.getStepsPerMillimeter()));
		po.writeLine(String.format(Locale.US, "; boundaries X %.2f-%.2f Y %.2f-%.2f, Z clearance %.2f, accel %.0f, max speed %.0f",
				config.minX, config.maxX, config.minY, config.maxY, config.zClearance, config.acceleration, config.maxSpeed));
		po.writeLine("; No heating, no extrusion, no bed leveling, no purge, no filament loading, no buzzer.");
		po.writeLine(String.format(Locale.US, "M73 P0 R%d ; progress 0%%, remaining minutes", lastRemaining));
		po.writeLine("M1002 gcode_claim_action : 13 ; display: homing");
		po.writeLine("M104 S0 ; nozzle heater stays off");
		po.writeLine("M140 S0 ; bed heater stays off");
		po.writeLine("M106 P1 S0 ; part cooling fan off (quieter)");
		po.writeLine("M106 P2 S0 ; aux fan off");
		po.writeLine("M106 P3 S0 ; chamber fan off");
		po.writeLine("G21 ; millimeters");
		po.writeLine("G90 ; absolute X/Y/Z coordinates");
		po.writeLine("M83 ; relative extrusion (extruder is never moved)");
		po.writeLine("M220 S100 ; 100% feedrate override, pitch depends on it");
		po.writeLine("M975 S0 ; vibration compensation off so step rates match the notes");
		if (config.loudMode) {
			writeLoudModeOn(po);
		}
		po.writeLine(String.format(Locale.US, "M204 S%.0f ; playback acceleration", config.acceleration));
		po.writeLine("G28 ; home all axes (cold, no bed leveling)");
		po.writeLine("G90");
		po.writeLine(String.format(Locale.US, "G1 Z%.2f F600 ; safe Z clearance (bed moves away from the nozzle)", config.zClearance));
		po.writeLine(String.format(Locale.US, "G1 X%.4f Y%.4f F%.0f ; go to the center of the music area", x, y, config.travelSpeed * 60d));
		po.writeLine("M400 ; synchronize: wait until positioning is finished");
		po.writeLine("M1002 gcode_claim_action : 0 ; display: printing");
		po.writeLine(MUSIC_START_MARKER);
	}

	@Override
	public void wait(GCodeOutput po, double time) throws IOException {
		if (time <= 0) {
			return;
		}
		lastWasNote = false;
		long ms = Math.round(time * 1000d);
		if (ms > 0) {
			po.writeLine("G4 P" + ms);
			report.waits++;
		}
		advanceTime(po, time);
	}

	/**
	 * @param time seconds
	 * @param motorSpeed belt speed of motor A and motor B, mm/min (always >= 0)
	 */
	@Override
	public void move(GCodeOutput po, double time, double... motorSpeed) throws IOException {
		if (time <= 0) {
			return;
		}
		double sA = motorSpeed.length > 0 ? Math.abs(motorSpeed[0]) / 60d : 0; // mm/s
		double sB = motorSpeed.length > 1 ? Math.abs(motorSpeed[1]) / 60d : 0; // mm/s
		if (sA <= 0 && sB <= 0) {
			wait(po, time);
			return;
		}
		// Keep the cartesian speed under the limit by moving notes down by whole octaves.
		while (Math.sqrt((sA * sA + sB * sB) / 2d) > config.maxSpeed) {
			if (sA >= sB) {
				sA /= 2d;
			} else {
				sB /= 2d;
			}
			report.foldedNotes++;
		}

		// very short notes get no gap, so that they do not disappear
		if (config.clearNotes && lastWasNote && time >= 0.060) {
			wait(po, 0.025);
			time -= 0.025;
		}

		double remaining = time;
		int guard = 0;
		while (remaining > 1e-9 && guard++ < 100000) {
			int[][] combos = {{dirA, dirB}, {dirA, -dirB}, {-dirA, dirB}, {-dirA, -dirB}};
			int[] best = null;
			double bestTime = -1;
			for (int[] combo : combos) {
				double vA = combo[0] * sA, vB = combo[1] * sB;
				double vx = (vA + vB) / 2d, vy = (vA - vB) / 2d;
				double t = timeToBoundary(vx, vy);
				if (t >= remaining) {
					best = combo;
					bestTime = remaining;
					break;
				}
				if (t > bestTime + 1e-12) {
					best = combo;
					bestTime = t;
				}
			}
			if (best == null || bestTime < 1e-6) {
				// Stuck in a corner along the only allowed direction: reposition towards the center.
				reposition(po, Math.min(remaining, 0.05), Math.max(sA, sB));
				remaining -= Math.min(remaining, 0.05);
				continue;
			}
			if (best[0] != dirA || best[1] != dirB) {
				report.directionChanges++;
			}
			dirA = best[0];
			dirB = best[1];
			double dt = Math.min(bestTime, remaining);
			if (dt < remaining && remaining - dt < config.minSegment && remaining > 2 * config.minSegment) {
				// turn a little earlier so that the part after the reversal is not a tiny move
				dt = remaining - config.minSegment;
			}
			double vA = dirA * sA, vB = dirB * sB;
			double vx = (vA + vB) / 2d, vy = (vA - vB) / 2d;
			emitMove(po, x + vx * dt, y + vy * dt, dt);
			remaining -= dt;
		}
		lastWasNote = true;
	}

	/** X/Y current back to the value used by Bambu's own start G-code, motor noise reduction off. */
	public static void writeLoudModeOn(GCodeOutput po) throws IOException {
		po.writeLine("M17 X1.2 Y1.2 ; X/Y motor current to Bambu's default (a previous job's end G-code lowers it)");
		po.writeLine("M982.2 S0 ; cog noise reduction off: the motors sing louder");
	}

	private void reposition(GCodeOutput po, double dt, double speed) throws IOException {
		double cx = centerX(), cy = centerY();
		double dx = cx - x, dy = cy - y;
		double len = Math.hypot(dx, dy);
		double step = Math.min(len, Math.max(1, speed * dt));
		report.repositions++;
		emitMove(po, x + dx / len * step, y + dy / len * step, dt);
	}

	private void emitMove(GCodeOutput po, double targetX, double targetY, double dt) throws IOException {
		double nx = round4(clamp(targetX, config.minX, config.maxX));
		double ny = round4(clamp(targetY, config.minY, config.maxY));
		double distance = Math.hypot(nx - x, ny - y);
		if (distance < 0.0002) {
			// too small to be represented: keep the time line correct with a dwell
			wait(po, dt);
			return;
		}
		double speed = distance / dt; // mm/s
		po.writeLine(String.format(Locale.US, "G1 X%.4f Y%.4f F%.3f", nx, ny, speed * 60d));
		x = nx;
		y = ny;
		report.moves++;
		report.maxSpeed = Math.max(report.maxSpeed, speed);
		report.shortestMove = Math.min(report.shortestMove, dt);
		if (dt < SHORT_SEGMENT_SECONDS) {
			report.shortMoves++;
		}
		report.minX = Math.min(report.minX, x);
		report.maxX = Math.max(report.maxX, x);
		report.minY = Math.min(report.minY, y);
		report.maxY = Math.max(report.maxY, y);
		advanceTime(po, dt);
	}

	private double timeToBoundary(double vx, double vy) {
		double tx = Double.POSITIVE_INFINITY, ty = Double.POSITIVE_INFINITY;
		if (vx > 1e-12) tx = (config.maxX - x) / vx;
		else if (vx < -1e-12) tx = (config.minX - x) / vx;
		if (vy > 1e-12) ty = (config.maxY - y) / vy;
		else if (vy < -1e-12) ty = (config.minY - y) / vy;
		return Math.max(0, Math.min(tx, ty));
	}

	private void advanceTime(GCodeOutput po, double dt) throws IOException {
		elapsed += dt;
		if (totalDuration <= 0) {
			return;
		}
		int percent = (int) Math.min(99, Math.floor(elapsed / totalDuration * 100d));
		int remaining = remainingMinutes();
		if (percent > lastPercent || remaining != lastRemaining) {
			percent = Math.max(percent, lastPercent);
			po.writeLine(String.format(Locale.US, "M73 P%d R%d", percent, remaining));
			lastPercent = percent;
			lastRemaining = remaining;
		}
	}

	private int remainingMinutes() {
		return (int) Math.ceil(Math.max(0, totalDuration - elapsed) / 60d);
	}

	@Override
	public void goTo(GCodeOutput po, double time, double... position) throws IOException {
		emitMove(po, position[0], position[1], time);
	}

	@Override
	public void stop(GCodeOutput po) throws IOException {
		po.writeLine(MUSIC_END_MARKER);
		po.writeLine("M400 ; synchronize: wait for the last note to finish");
		po.writeLine("M975 S1 ; restore vibration compensation");
		if (config.loudMode) {
			po.writeLine("M982.2 S1 ; restore cog noise reduction");
		}
		po.writeLine("M104 S0 ; heaters off (were never on)");
		po.writeLine("M140 S0");
		po.writeLine("M106 P1 S0");
		po.writeLine("M73 P100 R0 ; job finished");
		po.writeLine("M18 X Y ; release X/Y motors");
		po.writeLine("; END");
		report.totalDuration = totalDuration > 0 ? totalDuration : elapsed;
		if (report.shortMoves > 0) {
			report.warnings.add(String.format(Locale.US, "%d moves shorter than %.0f ms (may sound smoothed)", report.shortMoves, SHORT_SEGMENT_SECONDS * 1000));
		}
		if (report.foldedNotes > 0) {
			report.warnings.add(report.foldedNotes + " notes moved down an octave to respect the max speed");
		}
		if (report.repositions > 0) {
			report.warnings.add(report.repositions + " corner repositioning moves");
		}
		if (report.moves > 0 && (report.minX < config.minX - 1e-3 || report.maxX > config.maxX + 1e-3
				|| report.minY < config.minY - 1e-3 || report.maxY > config.maxY + 1e-3)) {
			report.errors.add("Movement left the configured boundaries");
		}
		if (report.maxSpeed > config.maxSpeed + 1e-3) {
			report.errors.add(String.format(Locale.US, "Speed %.1f mm/s exceeds the limit", report.maxSpeed));
		}
	}

	@Override
	public Motor getMotor(int number) {
		return number == 0 ? motorA : motorB;
	}

	@Override
	public boolean isBiggerThanMax(int motor, double val) {
		return val > (motor == 0 ? config.maxX : config.maxY);
	}

	@Override
	public boolean isSmallerThanMin(int motor, double val) {
		return val < (motor == 0 ? config.minX : config.minY);
	}

	private static double clamp(double v, double min, double max) {
		return Math.max(min, Math.min(max, v));
	}

	private static double round4(double v) {
		return Math.round(v * 10000d) / 10000d;
	}

	public static String formatDuration(double seconds) {
		long s = Math.round(seconds);
		return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
	}
}
