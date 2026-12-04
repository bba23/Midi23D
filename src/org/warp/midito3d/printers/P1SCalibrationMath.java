package org.warp.midito3d.printers;

import java.io.File;
import java.io.IOException;
import java.util.Locale;

/**
 * Calibration formula for the Bambu Lab P1S and a self-test that proves it against the real converter.
 *
 * <p><b>Why the formula is right for this converter.</b> For a note of f Hz the converter commands a belt
 * speed v = f / s (mm/s), where s is the steps/mm set in Midi23D. The CoreXY move it writes makes the
 * firmware move motor A (or B) by that belt speed. The motor then really makes v × S steps per second,
 * where S is the printer's true value, so the pitch you hear is
 * <pre>  measured = k × f × S / s</pre>
 * (k is an unknown constant, e.g. microstepping, the same for every note). Only s can be changed.
 * To hear the target T when playing T:  T = k × T × S / s'  so  s' = k × S. And from the measurement,
 * k × S = s × measured / T. Therefore:
 * <pre>  s' = s × measured / T</pre>
 * One correction is enough when the measurement is exact; repeating it only removes measurement error.
 * The song speed does not appear: it changes note durations, never belt speeds.</p>
 */
public final class P1SCalibrationMath {

	public static final double TARGET_HZ = P1SCalibration.REFERENCE_HZ;
	/** A motor counts as calibrated when its measured reference tone is within this many Hz of 440. */
	public static final double TOLERANCE_HZ = 2.0;
	/** Measurements outside this range cannot be a usable reading of the reference tone. */
	public static final double MIN_MEASURABLE_HZ = 10, MAX_MEASURABLE_HZ = 20000;

	private P1SCalibrationMath() {
	}

	/** @return the corrected steps/mm: current × measured / target */
	public static double correctedStepsPerMm(double currentStepsPerMm, double measuredHz, double targetHz) {
		if (currentStepsPerMm <= 0 || measuredHz <= 0 || targetHz <= 0) {
			throw new IllegalArgumentException("values must be positive");
		}
		return currentStepsPerMm * measuredHz / targetHz;
	}

	public static double correctedStepsPerMm(double currentStepsPerMm, double measuredHz) {
		return correctedStepsPerMm(currentStepsPerMm, measuredHz, TARGET_HZ);
	}

	/** @return the distance from ref in cents (100 cents = 1 semitone) */
	public static double cents(double hz, double refHz) {
		return 1200d * Math.log(hz / refHz) / Math.log(2);
	}

	public static boolean isCalibrated(double measuredHz) {
		return Math.abs(measuredHz - TARGET_HZ) <= TOLERANCE_HZ;
	}

	/**
	 * @return a warning when the reading looks like a harmonic / octave error of the reference tone, or null
	 */
	public static String harmonicHint(double measuredHz) {
		if (measuredHz < MIN_MEASURABLE_HZ || measuredHz > MAX_MEASURABLE_HZ) {
			return "This value cannot be the reference tone. Measure again (see 'Tuner problems').";
		}
		double[] multiples = {0.25, 0.5, 2, 3, 4};
		String[] names = {"two octaves below", "one octave below", "one octave above (2nd harmonic)", "the 3rd harmonic", "two octaves above (4th harmonic)"};
		for (int i = 0; i < multiples.length; i++) {
			if (Math.abs(cents(measuredHz, TARGET_HZ * multiples[i])) < 35) {
				return String.format(Locale.US, "%.1f Hz is %s of 440 Hz. If the tuner jumps between values, it may be reading a harmonic: "
						+ "use the lowest steady value, or the ÷2 / ×2 buttons if you are sure.", measuredHz, names[i]);
			}
		}
		return null;
	}

	/** Result of {@link #selfTest()}. */
	public static final class SelfTest {
		public boolean passed;
		public String details;
	}

	/**
	 * Proves the formula with the real generator: a simulated printer whose true steps/mm differ from the
	 * values set in Midi23D plays the real calibration G-code; the pitch is computed back from the G-code,
	 * the formula is applied, and a new calibration file must then play exactly 440 Hz.
	 */
	public static SelfTest selfTest() {
		SelfTest t = new SelfTest();
		StringBuilder sb = new StringBuilder();
		try {
			double setA = 80, setB = 80;
			double trueA = 83.7, trueB = 76.2; // unknown to the converter
			double[] m1 = simulateMeasurement(setA, setB, trueA, trueB);
			double newA = correctedStepsPerMm(setA, m1[0]);
			double newB = correctedStepsPerMm(setB, m1[1]);
			double[] m2 = simulateMeasurement(newA, newB, trueA, trueB);
			t.passed = Math.abs(m2[0] - TARGET_HZ) < 0.05 && Math.abs(m2[1] - TARGET_HZ) < 0.05;
			sb.append(String.format(Locale.US, "Simulated printer: true steps/mm A %.2f, B %.2f, Midi23D set to %.0f / %.0f.%n", trueA, trueB, setA, setB));
			sb.append(String.format(Locale.US, "Round 1 pitch from the generated G-code: A %.2f Hz, B %.2f Hz%n", m1[0], m1[1]));
			sb.append(String.format(Locale.US, "Formula: A %.0f × %.2f / 440 = %.4f, B %.0f × %.2f / 440 = %.4f%n", setA, m1[0], newA, setB, m1[1], newB));
			sb.append(String.format(Locale.US, "Round 2 pitch with corrected values: A %.3f Hz, B %.3f Hz -> %s", m2[0], m2[1], t.passed ? "PASS" : "FAIL"));
		} catch (Exception e) {
			t.passed = false;
			sb.append("Self-test error: ").append(e);
		}
		t.details = sb.toString();
		return t;
	}

	/**
	 * Generates the calibration G-code with the set steps/mm and computes, from the G-code, the step rate
	 * of each motor on a printer whose true steps/mm are trueA / trueB.
	 * @return {pitch of motor A, pitch of motor B} during the measurement windows
	 */
	public static double[] simulateMeasurement(double setA, double setB, double trueA, double trueB) throws IOException {
		File f = File.createTempFile("midi23d-cal-selftest", ".gcode");
		try {
			PrinterBambuP1S.Config cfg = new PrinterBambuP1S.Config();
			P1SCalibration.write(new PrinterBambuP1S(new Motor(setA), new Motor(setB), cfg), new GCodeOutput(f));
			P1SGCodeValidator.Result r = P1SGCodeValidator.validate(f, cfg, trueA, trueB);
			if (!r.isOk()) {
				throw new IOException("calibration G-code is not valid: " + r.errors);
			}
			double sumA = 0, tA = 0, sumB = 0, tB = 0;
			for (double[] m : r.motorFrequencies) { // {t, fA, fB}
				if (m[1] > 0 && m[2] < m[1] * 1e-6) { sumA += m[1] * m[0]; tA += m[0]; }
				if (m[2] > 0 && m[1] < m[2] * 1e-6) { sumB += m[2] * m[0]; tB += m[0]; }
			}
			return new double[]{sumA / tA, sumB / tB};
		} finally {
			f.delete();
		}
	}
}
