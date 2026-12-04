package org.warp.midito3d.gui;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.Properties;

import org.warp.midito3d.gui.printers.ModelBambuP1S;

/**
 * Saves the calibrated P1S motor values in the user's home folder
 * ({@code ~/.midi23d/p1s-calibration.properties}) and loads them at start-up.
 */
public final class P1SSettingsStore {

	private P1SSettingsStore() {
	}

	public static File file() {
		String override = System.getProperty("midi23d.settings");
		if (override != null) return new File(override);
		return new File(new File(System.getProperty("user.home"), ".midi23d"), "p1s-calibration.properties");
	}

	/** Loads the saved steps/mm into the model; keeps the defaults when nothing was saved. */
	public static void load(ModelBambuP1S model) {
		File f = file();
		if (!f.isFile()) return;
		Properties p = new Properties();
		try (InputStream in = Files.newInputStream(f.toPath())) {
			p.load(in);
			double a = Double.parseDouble(p.getProperty("stepsA", "0"));
			double b = Double.parseDouble(p.getProperty("stepsB", "0"));
			if (a > 0 && b > 0) {
				model.getMotor(0).ppi = a;
				model.getMotor(1).ppi = b;
			}
			model.calibrationStatus = p.getProperty("status", "");
		} catch (IOException | NumberFormatException e) {
			e.printStackTrace();
		}
	}

	/** @param status short description (e.g. "calibrated 2026-12-04, A ±0.4 Hz, B ±0.9 Hz") */
	public static void save(ModelBambuP1S model, String status) throws IOException {
		File f = file();
		if (f.getParentFile() != null) f.getParentFile().mkdirs();
		Properties p = new Properties();
		p.setProperty("stepsA", Double.toString(model.getMotor(0).ppi));
		p.setProperty("stepsB", Double.toString(model.getMotor(1).ppi));
		p.setProperty("status", status == null ? "" : status);
		model.calibrationStatus = p.getProperty("status");
		try (OutputStream out = Files.newOutputStream(f.toPath())) {
			p.store(out, "Midi23D - Bambu Lab P1S motor calibration (steps/mm of CoreXY motors A and B)");
		}
	}
}
