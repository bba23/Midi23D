package org.warp.midito3d.gui;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.warp.midito3d.printers.PrinterBambuP1S;

/**
 * Computer-speaker preview of P1S music G-code. Each motor sounds at belt speed (mm/s) x 5,
 * the rule measured on a P1S. The tone color and loudness are only an imitation.
 */
public final class PrinterPreview {

	public static final int SAMPLE_RATE = 22050;
	private static final Pattern MOVE = Pattern.compile("^G1 X([\\d.]+) Y([\\d.]+) F([\\d.]+)");
	private static final Pattern DWELL = Pattern.compile("^G4 P([\\d.]+)");

	private PrinterPreview() {
	}

	/** @return 16 bit little endian mono samples of the music part of the file */
	public static byte[] render(File gcode) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		boolean music = false;
		double x = Double.NaN, y = Double.NaN, time = 0, phaseA = 0, phaseB = 0;
		long written = 0;
		// loudness and pitch of the two motors: faded over a few ms, so that fast notes do not click
		double gainA = 0, gainB = 0, heldA = 0, heldB = 0;
		final double fade = 1d / (0.004 * SAMPLE_RATE);
		for (String line : Files.readAllLines(gcode.toPath(), StandardCharsets.UTF_8)) {
			if (line.startsWith(PrinterBambuP1S.MUSIC_START_MARKER)) music = true;
			if (line.startsWith(PrinterBambuP1S.MUSIC_END_MARKER)) break;
			double duration = 0, toneA = 0, toneB = 0;
			Matcher move = MOVE.matcher(line), dwell = DWELL.matcher(line);
			if (move.find()) {
				double nx = Double.parseDouble(move.group(1)), ny = Double.parseDouble(move.group(2));
				double speed = Double.parseDouble(move.group(3)) / 60d;
				if (music && speed > 0) {
					double dx = nx - x, dy = ny - y;
					duration = Math.hypot(dx, dy) / speed;
					if (duration > 0) {
						toneA = Math.abs(dx + dy) / duration * 5;
						toneB = Math.abs(dx - dy) / duration * 5;
					}
				}
				x = nx;
				y = ny;
			} else if (music && dwell.find()) {
				duration = Double.parseDouble(dwell.group(1)) / 1000d;
			}
			time += duration;
			for (long end = Math.round(time * SAMPLE_RATE); written < end; written++) {
				if (toneA >= 20) heldA = toneA; // while fading out, keep sounding the last pitch
				if (toneB >= 20) heldB = toneB;
				gainA = toneA >= 20 ? Math.min(1, gainA + fade) : Math.max(0, gainA - fade);
				gainB = toneB >= 20 ? Math.min(1, gainB + fade) : Math.max(0, gainB - fade);
				phaseA += heldA / SAMPLE_RATE;
				phaseB += heldB / SAMPLE_RATE;
				int v = (int) ((gainA * voice(phaseA) + gainB * voice(phaseB)) * 8000);
				out.write(v & 0xff);
				out.write((v >> 8) & 0xff);
			}
		}
		return out.toByteArray();
	}

	private static double voice(double phase) {
		return Math.sin(2 * Math.PI * phase) + 0.5 * Math.sin(4 * Math.PI * phase);
	}
}
