package org.warp.midito3d.gui.printers;

import org.warp.midito3d.printers.PrinterBambuP1S;

/**
 * Bambu Lab P1S, CoreXY kinematics: music is played only with the two belt motors (A and B).
 */
public class ModelBambuP1S implements PrinterModel {

	public static final double DEFAULT_SONG_SPEED = 0.5d;
	public static final double DEFAULT_TONE_MULTIPLIER = 1d;

	private final MotorSetting[] motors = new MotorSetting[]{
			new MotorSetting(StandardPrinters.BAMBU_P1S_DEFAULT_STEPS_PER_MM),
			new MotorSetting(StandardPrinters.BAMBU_P1S_DEFAULT_STEPS_PER_MM)};
	public final PrinterBambuP1S.Config config = new PrinterBambuP1S.Config();
	/** Last saved calibration result, shown in the P1S panel (empty = not calibrated yet). */
	public String calibrationStatus = "";
	/** Last used song settings, proposed again for the next song. */
	public double songSpeed = DEFAULT_SONG_SPEED, toneMultiplier = DEFAULT_TONE_MULTIPLIER;

	@Override
	public int getMotorsCount() {
		return 2;
	}

	@Override
	public MotorSetting getMotor(int number) {
		return motors[number];
	}

	@Override
	public String getName() {
		return "Bambu Lab P1S (CoreXY)";
	}

	@Override
	public String toString() {
		return getName();
	}

	@Override
	public String getMotorName(int i) {
		switch (i) {
			case 0:
				return "Motor A (X steps/mm)";
			case 1:
				return "Motor B (Y steps/mm)";
			default:
				return "err";
		}
	}

	/** Restores the initial P1S values (steps/mm, boundaries, Z clearance, acceleration, speed). */
	public void resetToDefaults() {
		motors[0].ppi = StandardPrinters.BAMBU_P1S_DEFAULT_STEPS_PER_MM;
		motors[1].ppi = StandardPrinters.BAMBU_P1S_DEFAULT_STEPS_PER_MM;
		config.resetToDefaults();
		songSpeed = DEFAULT_SONG_SPEED;
		toneMultiplier = DEFAULT_TONE_MULTIPLIER;
	}

	@Override
	public PrinterBambuP1S createPrinterObject(PrinterModelArea printerModelArea) {
		// the generic area settings do not apply: the P1S uses its own boundaries
		return new PrinterBambuP1S(motors[0].createMotorObject(), motors[1].createMotorObject(), config);
	}

	@Override
	public double getDefaultSongSpeed() {
		return songSpeed;
	}

	@Override
	public double getDefaultToneMultiplier() {
		return toneMultiplier;
	}

	@Override
	public boolean usesGenericAreaSettings() {
		return false;
	}
}
