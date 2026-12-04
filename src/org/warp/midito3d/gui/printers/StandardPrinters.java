package org.warp.midito3d.gui.printers;

public class StandardPrinters {

	public static final MotorSetting[] ANET_A8_DEFAULT_AXIS_STEPS_PER_MM = new MotorSetting[]{new MotorSetting(100), new MotorSetting(100), new MotorSetting(400), new MotorSetting(100)};
	public static final MotorSetting[] LABISTS_ET4_DEFAULT_AXIS_STEPS_PER_MM = new MotorSetting[]{new MotorSetting(80), new MotorSetting(80), new MotorSetting(400), new MotorSetting(500)};
	/** Generic cartesian X/Y printer (80 steps/mm belts). */
	public static final MotorSetting[] GENERIC_XY_DEFAULT_AXIS_STEPS_PER_MM = new MotorSetting[]{new MotorSetting(80), new MotorSetting(80)};
	/**
	 * Bambu Lab P1S: firmware X/Y steps/mm, applied to CoreXY motors A and B.
	 * 80 is an initial value, not a confirmed specification: calibrate it with the calibration G-code.
	 */
	public static final int BAMBU_P1S_DEFAULT_STEPS_PER_MM = 80;
}
