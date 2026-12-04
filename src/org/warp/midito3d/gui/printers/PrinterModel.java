package org.warp.midito3d.gui.printers;

import org.warp.midito3d.printers.Printer;

public interface PrinterModel {
	public int getMotorsCount();
	// take the motor configuration (steps/mm) from DEFAULT_AXIS_STEPS_PER_UNIT
	public MotorSetting getMotor(int number);
	public String getName();
	public String getMotorName(int i);
	public Printer createPrinterObject(PrinterModelArea printerModelArea);

	/** @return the song speed proposed when this model is selected */
	default double getDefaultSongSpeed() {
		return 1d;
	}

	/** @return the tone multiplier proposed when this model is selected */
	default double getDefaultToneMultiplier() {
		return 1d;
	}

	/** @return false if the generic area / Z / extruder settings do not apply to this model */
	default boolean usesGenericAreaSettings() {
		return true;
	}
}
