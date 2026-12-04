package org.warp.midito3d.gui;

import java.util.ArrayList;
import java.util.List;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.TargetDataLine;

import org.jtransforms.fft.DoubleFFT_1D;

/**
 * Optional automatic pitch measurement with the computer's microphone: records a few seconds and finds
 * the spectral peaks (Hann window, zero-padded FFT, parabolic interpolation). Several peaks are returned
 * because stepper motors produce harmonics; the one closest to the expected tone is proposed.
 */
public final class FrequencyDetector {

	public static final float SAMPLE_RATE = 44100f;
	public static final double MIN_HZ = 20, MAX_HZ = 5000;

	public static final class Peak {
		public final double hz;
		/** relative to the strongest peak, 0..1 */
		public final double strength;

		Peak(double hz, double strength) {
			this.hz = hz;
			this.strength = strength;
		}
	}

	public static final class Result {
		/** RMS level of the recording, 0..1 */
		public double level;
		public final List<Peak> peaks = new ArrayList<>();
		/** proposed frequency (Hz), 0 if none */
		public double best;
		public String error;
	}

	private FrequencyDetector() {
	}

	private static AudioFormat format() {
		return new AudioFormat(SAMPLE_RATE, 16, 1, true, false);
	}

	public static boolean isMicrophoneAvailable() {
		try {
			return AudioSystem.isLineSupported(new DataLine.Info(TargetDataLine.class, format()));
		} catch (Exception e) {
			return false;
		}
	}

	/** Records from the default microphone (blocking) and analyzes the recording. */
	public static Result listen(double seconds, double expectedHz) {
		Result r;
		TargetDataLine line = null;
		try {
			line = AudioSystem.getTargetDataLine(format());
			line.open(format());
			line.start();
			int total = (int) (SAMPLE_RATE * seconds) * 2;
			byte[] buf = new byte[total];
			int read = 0;
			while (read < total) {
				int n = line.read(buf, read, Math.min(4096, total - read));
				if (n <= 0) break;
				read += n;
			}
			double[] samples = new double[read / 2];
			for (int i = 0; i < samples.length; i++) {
				samples[i] = (short) ((buf[2 * i] & 0xff) | (buf[2 * i + 1] << 8)) / 32768d;
			}
			r = analyze(samples, SAMPLE_RATE, expectedHz);
		} catch (LineUnavailableException | SecurityException | IllegalArgumentException e) {
			r = new Result();
			r.error = "Microphone not available: " + e.getMessage();
		} finally {
			if (line != null) {
				line.stop();
				line.close();
			}
		}
		return r;
	}

	/** Finds the spectral peaks of a mono recording. */
	public static Result analyze(double[] samples, float sampleRate, double expectedHz) {
		Result r = new Result();
		int len = samples.length;
		if (len < 1024) {
			r.error = "Recording too short";
			return r;
		}
		double sum = 0;
		for (double s : samples) sum += s * s;
		r.level = Math.sqrt(sum / len);
		if (r.level < 1e-4) {
			r.error = "Silence: check that the microphone is on and allowed";
			return r;
		}
		int n = 1;
		while (n < len * 4 || n < 65536) n <<= 1; // zero padding: finer frequency grid
		double[] a = new double[n];
		double mean = 0;
		for (double s : samples) mean += s;
		mean /= len;
		for (int i = 0; i < len; i++) {
			double w = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / (len - 1));
			a[i] = (samples[i] - mean) * w;
		}
		new DoubleFFT_1D(n).realForward(a);
		int bins = n / 2;
		double[] mag = new double[bins];
		for (int k = 1; k < bins; k++) {
			mag[k] = Math.hypot(a[2 * k], a[2 * k + 1]);
		}
		double binHz = sampleRate / n;
		int kMin = Math.max(2, (int) (MIN_HZ / binHz)), kMax = Math.min(bins - 2, (int) (MAX_HZ / binHz));
		// local maxima over a +-3 Hz neighbourhood
		int radius = Math.max(1, (int) Math.round(3 / binHz));
		List<double[]> found = new ArrayList<>(); // {hz, magnitude}
		double maxMag = 0;
		for (int k = kMin; k <= kMax; k++) {
			double m = mag[k];
			boolean isMax = true;
			for (int j = Math.max(1, k - radius); j <= Math.min(bins - 1, k + radius) && isMax; j++) {
				if (mag[j] > m) isMax = false;
			}
			if (!isMax || m <= 0) continue;
			double l = Math.log(mag[k - 1] + 1e-30), c = Math.log(m), rr = Math.log(mag[k + 1] + 1e-30);
			double den = l - 2 * c + rr;
			double offset = den == 0 ? 0 : 0.5 * (l - rr) / den;
			found.add(new double[]{(k + offset) * binHz, m});
			maxMag = Math.max(maxMag, m);
		}
		found.sort((x, y) -> Double.compare(y[1], x[1]));
		for (double[] f : found) {
			if (f[1] < maxMag * 0.10 || r.peaks.size() >= 6) break;
			r.peaks.add(new Peak(f[0], f[1] / maxMag));
		}
		if (r.peaks.isEmpty()) {
			r.error = "No clear tone found";
			return r;
		}
		r.best = r.peaks.get(0).hz;
		if (expectedHz > 0) {
			double bestDist = Double.MAX_VALUE;
			for (Peak p : r.peaks) {
				double dist = Math.abs(Math.log(p.hz / expectedHz));
				if (p.strength >= 0.25 && dist < bestDist) {
					bestDist = dist;
					r.best = p.hz;
				}
			}
		}
		return r;
	}
}
