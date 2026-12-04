package org.warp.midito3d.printers;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reads back a G-code file generated for the Bambu Lab P1S and checks it without running it:
 * coordinate modes, boundaries, speeds, acceleration, forbidden commands (heating, extrusion,
 * buzzer, leveling, filament loading), progress reporting and synchronization.
 * It also recomputes the step rate of each CoreXY motor for every musical move.
 */
public class P1SGCodeValidator {

	public static class Result {
		public final List<String> errors = new ArrayList<>();
		public final List<String> warnings = new ArrayList<>();
		public int lines, musicMoves, musicWaits, m73Count;
		public double musicDuration;
		public double maxSpeed;
		public double maxAcceleration;
		public double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
		/** For every musical move: {duration s, motor A step rate Hz, motor B step rate Hz}. */
		public final List<double[]> motorFrequencies = new ArrayList<>();

		public boolean isOk() {
			return errors.isEmpty();
		}

		public String summary() {
			return String.format(Locale.US,
					"%s: %d lines, %d musical moves, %d rests, music %s, X %.2f-%.2f, Y %.2f-%.2f, max speed %.1f mm/s, accel %.0f mm/s², %d progress updates, %d errors, %d warnings",
					isOk() ? "VALID" : "INVALID", lines, musicMoves, musicWaits, PrinterBambuP1S.formatDuration(musicDuration),
					minX, maxX, minY, maxY, maxSpeed, maxAcceleration, m73Count, errors.size(), warnings.size());
		}
	}

	public static Result validate(File file, PrinterBambuP1S.Config cfg, double stepsPerMmA, double stepsPerMmB) throws IOException {
		List<String> lines = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
		Result r = new Result();
		r.lines = lines.size();

		boolean absolute = false;
		boolean homed = false;
		boolean inMusic = false, musicEnded = false, sawStart = false, sawEnd = false;
		boolean syncBeforeMusic = false, syncAfterMusic = false;
		Double x = null, y = null;
		double z = Double.NaN;
		int lastP = -1;
		int lastR = Integer.MAX_VALUE;
		boolean completed = false;
		final double eps = 1e-3;

		for (int n = 0; n < lines.size(); n++) {
			String raw = lines.get(n);
			String where = "line " + (n + 1) + ": ";
			if (raw.startsWith(PrinterBambuP1S.MUSIC_START_MARKER)) {
				inMusic = true;
				sawStart = true;
				if (!absolute) r.errors.add(where + "music starts without G90 absolute mode");
				if (!homed) r.errors.add(where + "music starts before homing");
				if (Double.isNaN(z) || z < 1) r.errors.add(where + "music starts without a safe Z clearance");
				continue;
			}
			if (raw.startsWith(PrinterBambuP1S.MUSIC_END_MARKER)) {
				inMusic = false;
				musicEnded = true;
				sawEnd = true;
				continue;
			}
			int sc = raw.indexOf(';');
			String code = (sc >= 0 ? raw.substring(0, sc) : raw).trim();
			if (code.isEmpty()) continue;
			String upper = code.toUpperCase(Locale.ROOT);
			String[] parts = upper.split("\\s+");
			String cmd = parts[0];
			Map<Character, Double> p = params(parts);

			switch (cmd) {
				case "M300": case "M1006":
					r.errors.add(where + "buzzer/speaker command " + cmd); break;
				case "M109": case "M190":
					r.errors.add(where + "heating command " + cmd); break;
				case "M104": case "M140":
					if (p.getOrDefault('S', 0d) > 0) r.errors.add(where + "heater set above 0: " + code);
					break;
				case "G29": case "G29.1": case "G29.2": case "M620": case "M621": case "M622": case "M623": case "M1002":
					if (!cmd.equals("M1002")) r.errors.add(where + "leveling / filament command " + cmd);
					else if (upper.contains("GCODE_CLAIM_ACTION") && !upper.matches(".*:\\s*(0|13)\\s*$"))
						r.warnings.add(where + "unexpected display action " + code);
					break;
				case "M17":
					if (p.getOrDefault('X', 0d) > 1.2 || p.getOrDefault('Y', 0d) > 1.2 || p.containsKey('Z') || p.containsKey('E'))
						r.errors.add(where + "motor current above Bambu's default or on Z/E: " + code);
					break;
				case "G90": absolute = true; break;
				case "G91": absolute = false; break;
				case "G28":
					homed = true; x = null; y = null; z = 0; break;
				case "M400":
					if (!sawStart) syncBeforeMusic = true;
					if (musicEnded) syncAfterMusic = true;
					break;
				case "M204":
					double a = p.getOrDefault('S', 0d);
					r.maxAcceleration = Math.max(r.maxAcceleration, a);
					if (a > PrinterBambuP1S.P1S_MAX_ACCELERATION) r.errors.add(where + "acceleration above the P1S limit");
					break;
				case "M73":
					if (p.containsKey('P')) {
						int pc = (int) Math.round(p.get('P'));
						r.m73Count++;
						if (pc < lastP) r.errors.add(where + "progress goes backwards");
						if (pc >= 100 && !musicEnded) r.errors.add(where + "job reported as completed before the music ended");
						if (pc >= 100) completed = true;
						lastP = pc;
					}
					if (p.containsKey('R')) {
						int rem = (int) Math.round(p.get('R'));
						if (rem > lastR) r.warnings.add(where + "remaining time increases");
						lastR = rem;
					}
					break;
				case "G4":
					if (inMusic) {
						r.musicDuration += p.containsKey('P') ? p.get('P') / 1000d : p.getOrDefault('S', 0d);
						r.musicWaits++;
					}
					break;
				case "G0": case "G1":
					if (p.containsKey('E')) r.errors.add(where + "extrusion is not allowed");
					if (!homed) r.errors.add(where + "move before homing");
					if (p.containsKey('Z')) {
						if (inMusic) r.errors.add(where + "Z movement during music");
						if (!absolute) r.errors.add(where + "relative Z move");
						z = p.get('Z');
						if (z < 1) r.errors.add(where + "Z clearance below 1 mm");
					}
					if (p.containsKey('X') || p.containsKey('Y')) {
						if (!absolute) r.errors.add(where + "relative X/Y move (expected G90)");
						double nx = p.containsKey('X') ? p.get('X') : (x == null ? Double.NaN : x);
						double ny = p.containsKey('Y') ? p.get('Y') : (y == null ? Double.NaN : y);
						if (nx < -eps || nx > PrinterBambuP1S.P1S_BED_SIZE + eps || ny < -eps || ny > PrinterBambuP1S.P1S_BED_SIZE + eps) {
							r.errors.add(where + "outside of the P1S bed");
						}
						if (inMusic) {
							if (nx < cfg.minX - eps || nx > cfg.maxX + eps || ny < cfg.minY - eps || ny > cfg.maxY + eps) {
								r.errors.add(where + String.format(Locale.US, "outside of the music area (X%.3f Y%.3f)", nx, ny));
							}
							if (!p.containsKey('F')) {
								r.errors.add(where + "musical move without feedrate");
							} else if (x != null && y != null) {
								double f = p.get('F') / 60d;
								double dx = nx - x, dy = ny - y;
								double dist = Math.hypot(dx, dy);
								double t = dist / f;
								r.musicDuration += t;
								r.musicMoves++;
								r.maxSpeed = Math.max(r.maxSpeed, f);
								if (f > cfg.maxSpeed + eps) r.errors.add(where + String.format(Locale.US, "speed %.1f mm/s above limit", f));
								// CoreXY: motor A follows X+Y, motor B follows X-Y
								double fA = Math.abs(dx + dy) / t * stepsPerMmA;
								double fB = Math.abs(dx - dy) / t * stepsPerMmB;
								r.motorFrequencies.add(new double[]{t, fA, fB});
							}
							r.minX = Math.min(r.minX, nx); r.maxX = Math.max(r.maxX, nx);
							r.minY = Math.min(r.minY, ny); r.maxY = Math.max(r.maxY, ny);
						}
						x = nx;
						y = ny;
					}
					if (p.containsKey('F') && p.get('F') / 60d > PrinterBambuP1S.P1S_MAX_SPEED + eps) {
						r.errors.add(where + "feedrate above the P1S maximum speed");
					}
					break;
				default:
					if (cmd.matches("T\\d+")) r.errors.add(where + "tool change / filament load " + cmd);
					break;
			}
		}
		if (!sawStart || !sawEnd) r.errors.add("music start/end markers missing");
		if (!syncBeforeMusic) r.errors.add("no M400 synchronization before the music");
		if (!syncAfterMusic) r.errors.add("no M400 synchronization after the music");
		if (!completed) r.errors.add("job never reports 100% progress at the end");
		if (r.m73Count < 2) r.warnings.add("few progress updates");
		return r;
	}

	private static Map<Character, Double> params(String[] parts) {
		Map<Character, Double> p = new HashMap<>();
		for (int i = 1; i < parts.length; i++) {
			String t = parts[i];
			if (t.length() < 2) continue;
			try {
				p.put(t.charAt(0), Double.parseDouble(t.substring(1)));
			} catch (NumberFormatException ignored) {
			}
		}
		return p;
	}
}
