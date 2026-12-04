package org.warp.midito3d.printers;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Calibration G-code for the Bambu Lab P1S: 440 Hz reference tones on CoreXY motor A and motor B,
 * plus a loudness test.
 *
 * <p>Measure the pitch you hear with a tuner app. If a reference tone of {@value #REFERENCE_HZ} Hz
 * sounds at f Hz, the right steps/mm for that motor is: current steps/mm × f / {@value #REFERENCE_HZ}.</p>
 */
public final class P1SCalibration {

	public static final double REFERENCE_HZ = 440d;

	private P1SCalibration() {
	}

	/**
	 * Loudness test: the same phrase 4 times, separated by 3 s of silence, each time with one more change:
	 * 1) printer as it is, 2) X/Y motor current reset to Bambu's default, 3) + cog noise reduction off,
	 * 4) + one octave higher (easier to hear and to record with a phone).
	 */
	public static void writeLoudnessTest(double spmA, double spmB, PrinterBambuP1S.Config cfg, GCodeOutput output) throws IOException {
		PrinterBambuP1S.Config quiet = cfg.copy();
		quiet.loudMode = false; // the test switches the loud settings on step by step
		PrinterBambuP1S printer = new PrinterBambuP1S(new Motor(spmA), new Motor(spmB), quiet);
		double[][] phrase = {
				{1.2, 440, 0}, {1.2, 0, 440}, {1.2, 440, 554.37},
				{0.3, 523.25, 0}, {0.3, 587.33, 0}, {0.3, 659.26, 0}, {0.3, 698.46, 0}, {0.3, 783.99, 0}, {0.6, 880, 659.26}};
		double phraseTime = 0;
		for (double[] n : phrase) phraseTime += n[0];
		double total = 2 + 4 * (phraseTime + 3);

		output.openAndLock();
		output.writeLine("; Midi23D P1S loudness test: 4 versions of the same phrase, 3 s pause between them.");
		output.writeLine("; 1 = as is, 2 = motor current reset to default, 3 = + cog noise reduction off, 4 = + one octave higher");
		printer.setTotalDuration(total);
		printer.initialize(output);
		printer.wait(output, 2);
		for (int version = 1; version <= 4; version++) {
			output.writeLine("M400");
			output.writeLine("; ---- version " + version);
			if (version == 2) output.writeLine("M17 X1.2 Y1.2 ; X/Y motor current to Bambu's default");
			if (version == 3) output.writeLine("M982.2 S0 ; cog noise reduction off");
			double tone = version == 4 ? 2 : 1;
			for (double[] n : phrase) {
				printer.move(output, n[0], n[1] * tone * 60d / spmA, n[2] * tone * 60d / spmB);
			}
			printer.wait(output, 3);
		}
		output.writeLine("M400");
		output.writeLine("M982.2 S1 ; restore cog noise reduction");
		printer.stop(output);
		output.close();
	}

	/** One part of the calibration file. */
	public static final class Segment {
		public final String label;
		public final double seconds;
		/** Requested step rate of motor A and motor B (Hz), 0 = still. */
		public final double freqA, freqB;
		/** 0 = cue / pause, 1 = measure motor A, 2 = measure motor B */
		public final int measure;

		Segment(String label, double seconds, double freqA, double freqB, int measure) {
			this.label = label;
			this.seconds = seconds;
			this.freqA = freqA;
			this.freqB = freqB;
			this.measure = measure;
		}
	}

	/** Cue tone (both motors, pure X move) the user waits for before the countdown starts. */
	public static final double CUE_HZ = 660d;
	/** Silence before the calibration file starts the cue, after homing (seconds). */
	public static final double LEAD_IN = 3d;

	/**
	 * The calibration schedule, after homing and {@link #LEAD_IN}. It does not depend on the
	 * song or on the song speed: every duration here is in real seconds.
	 */
	public static List<Segment> schedule() {
		List<Segment> seq = new ArrayList<>();
		seq.add(new Segment("Cue tone (both motors): start the countdown", 1.5, CUE_HZ, CUE_HZ, 0));
		seq.add(new Segment("Pause - get ready for motor A", 4, 0, 0, 0));
		seq.add(new Segment("MEASURE motor A (1st time)", 8, REFERENCE_HZ, 0, 1));
		seq.add(new Segment("Pause - get ready for motor B", 4, 0, 0, 0));
		seq.add(new Segment("MEASURE motor B (1st time)", 8, 0, REFERENCE_HZ, 2));
		seq.add(new Segment("Pause - motor A again", 4, 0, 0, 0));
		seq.add(new Segment("MEASURE motor A (2nd time)", 8, REFERENCE_HZ, 0, 1));
		seq.add(new Segment("Pause - motor B again", 4, 0, 0, 0));
		seq.add(new Segment("MEASURE motor B (2nd time)", 8, 0, REFERENCE_HZ, 2));
		seq.add(new Segment("Finished - the printer releases the motors", 3, 0, 0, 0));
		return seq;
	}

	/**
	 * Writes the calibration file: motor A alone and motor B alone at {@value #REFERENCE_HZ} Hz,
	 * twice each, after a cue tone. Only the X/Y belt motors move (no Z, extruder, buzzer, heating).
	 *
	 * @return the generator report (check {@link PrinterBambuP1S.Report#foldedNotes} == 0)
	 */
	public static PrinterBambuP1S.Report write(PrinterBambuP1S printer, GCodeOutput output) throws IOException {
		double spmA = printer.getMotor(0).getStepsPerMillimeter();
		double spmB = printer.getMotor(1).getStepsPerMillimeter();
		List<Segment> seq = schedule();
		double total = LEAD_IN;
		for (Segment s : seq) total += s.seconds;

		output.openAndLock();
		output.writeLine("; Midi23D P1S motor calibration. Reference tone: 440 Hz (A4).");
		output.writeLine(String.format(java.util.Locale.US, "; steps/mm used: motor A %.4f, motor B %.4f", spmA, spmB));
		output.writeLine("; After homing: cue tone, then motor A, motor B, motor A, motor B (8 s each, 4 s pauses).");
		output.writeLine("; new steps/mm = current steps/mm * measured Hz / 440");
		printer.setTotalDuration(total);
		printer.initialize(output);
		printer.wait(output, LEAD_IN);
		for (Segment s : seq) {
			output.writeLine("; " + s.label);
			if (s.freqA == 0 && s.freqB == 0) {
				printer.wait(output, s.seconds);
			} else {
				printer.move(output, s.seconds, s.freqA * 60d / spmA, s.freqB * 60d / spmB);
			}
		}
		printer.stop(output);
		output.close();
		return printer.getReport();
	}
}
