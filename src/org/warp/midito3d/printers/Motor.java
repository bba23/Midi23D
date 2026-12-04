package org.warp.midito3d.printers;

public class Motor {
	private final double stepsPerMillimeter;

	/**
	 * @param stepsPerMillimeter steps/mm, usually taken from DEFAULT_AXIS_STEPS_PER_UNIT
	 */
	public Motor(double stepsPerMillimeter) {
		this.stepsPerMillimeter = stepsPerMillimeter;
	}

	/**
	 * steps/mm
	 */
	public double getStepsPerMillimeter() {
		return stepsPerMillimeter;
	}
}
