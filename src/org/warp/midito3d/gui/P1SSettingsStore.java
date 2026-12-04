package org.warp.midito3d.gui;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.Properties;

import org.warp.midito3d.gui.printers.ModelBambuP1S;
import org.warp.midito3d.printers.PrinterBambuP1S;

/**
 * Saves the P1S settings in the user's home folder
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

	/** Loads the saved settings into the model; keeps the defaults for anything that was not saved. */
	public static void load(ModelBambuP1S model) {
		Properties p = read();
		// files written by older versions hold the old 80 steps/mm value: do not bring it back
		if (!"2".equals(p.getProperty("version"))) return;
		double a = number(p, "stepsA", 0), b = number(p, "stepsB", 0);
		if (a > 0 && b > 0) {
			model.getMotor(0).ppi = a;
			model.getMotor(1).ppi = b;
		}
		model.calibrationStatus = p.getProperty("status", "");
		model.songSpeed = Math.max(0.0001, Math.min(10000, number(p, "songSpeed", model.songSpeed)));
		model.toneMultiplier = Math.max(0.01, Math.min(100, number(p, "toneMultiplier", model.toneMultiplier)));
		PrinterBambuP1S.Config c = model.config;
		c.minX = number(p, "minX", c.minX);
		c.maxX = number(p, "maxX", c.maxX);
		c.minY = number(p, "minY", c.minY);
		c.maxY = number(p, "maxY", c.maxY);
		c.zClearance = number(p, "zClearance", c.zClearance);
		c.acceleration = number(p, "acceleration", c.acceleration);
		c.maxSpeed = number(p, "maxSpeed", c.maxSpeed);
		c.loudMode = Boolean.parseBoolean(p.getProperty("loudMode", String.valueOf(c.loudMode)));
		c.clearNotes = Boolean.parseBoolean(p.getProperty("clearNotes", String.valueOf(c.clearNotes)));
		if (!c.check().isEmpty()) {
			// a damaged file must not leave unusable limits behind
			PrinterBambuP1S.Config d = new PrinterBambuP1S.Config();
			c.minX = d.minX; c.maxX = d.maxX; c.minY = d.minY; c.maxY = d.maxY;
			c.zClearance = d.zClearance; c.acceleration = d.acceleration; c.maxSpeed = d.maxSpeed;
		}
	}

	/** @return the name of the printer model used last, or null */
	public static String lastModel() {
		return read().getProperty("model");
	}

	private static Properties read() {
		Properties p = new Properties();
		File f = file();
		if (f.isFile()) {
			try (InputStream in = Files.newInputStream(f.toPath())) {
				p.load(in);
			} catch (IOException | IllegalArgumentException e) {
				e.printStackTrace();
			}
		}
		return p;
	}

	private static double number(Properties p, String key, double fallback) {
		try {
			double v = Double.parseDouble(p.getProperty(key, ""));
			return Double.isFinite(v) ? v : fallback;
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	/** @param status short description of the last calibration, or empty */
	public static void save(ModelBambuP1S model, String status) throws IOException {
		model.calibrationStatus = status == null ? "" : status;
		Properties p = read();
		PrinterBambuP1S.Config c = model.config;
		p.setProperty("version", "2");
		p.setProperty("stepsA", Double.toString(model.getMotor(0).ppi));
		p.setProperty("stepsB", Double.toString(model.getMotor(1).ppi));
		p.setProperty("status", model.calibrationStatus);
		p.setProperty("songSpeed", Double.toString(model.songSpeed));
		p.setProperty("toneMultiplier", Double.toString(model.toneMultiplier));
		p.setProperty("minX", Double.toString(c.minX));
		p.setProperty("maxX", Double.toString(c.maxX));
		p.setProperty("minY", Double.toString(c.minY));
		p.setProperty("maxY", Double.toString(c.maxY));
		p.setProperty("zClearance", Double.toString(c.zClearance));
		p.setProperty("acceleration", Double.toString(c.acceleration));
		p.setProperty("maxSpeed", Double.toString(c.maxSpeed));
		p.setProperty("loudMode", Boolean.toString(c.loudMode));
		p.setProperty("clearNotes", Boolean.toString(c.clearNotes));
		write(p);
	}

	public static void saveLastModel(String name) throws IOException {
		Properties p = read();
		p.setProperty("model", name);
		write(p);
	}

	private static void write(Properties p) throws IOException {
		File f = file();
		if (f.getParentFile() != null) f.getParentFile().mkdirs();
		try (OutputStream out = Files.newOutputStream(f.toPath())) {
			p.store(out, "Midi23D - Bambu Lab P1S settings");
		}
	}
}
