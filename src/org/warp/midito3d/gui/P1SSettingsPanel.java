package org.warp.midito3d.gui;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleConsumer;

import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;

import org.warp.midito3d.gui.printers.ModelBambuP1S;
import org.warp.midito3d.printers.PrinterBambuP1S;

/**
 * Settings shown only when the Bambu Lab P1S (CoreXY) model is selected:
 * movement boundaries, Z clearance, acceleration, speed limit, estimated playback
 * duration and boundary validation.
 */
public class P1SSettingsPanel extends JPanel {

	private static final long serialVersionUID = 2297342394781256120L;
	private static final Color OK_COLOR = new Color(0, 120, 40);
	private static final Color WARN_COLOR = new Color(170, 100, 0);
	private static final Color ERROR_COLOR = new Color(190, 0, 0);

	private final PrinterPanel printerPanel;
	private ModelBambuP1S model;
	private boolean loading = false;

	private final JSpinner minX, maxX, minY, maxY, zClearance, acceleration, maxSpeed;
	private final JLabel areaLabel;
	private final JCheckBox loudMode;
	private final JCheckBox clearNotes;
	private final JLabel durationLabel;
	private final JLabel validationLabel;
	private JLabel note;

	public P1SSettingsPanel(PrinterPanel printerPanel) {
		this.printerPanel = printerPanel;
		setLayout(new GridBagLayout());
		setBackground(Color.white);
		setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createTitledBorder("Bambu Lab P1S - CoreXY, X/Y motors only"),
				BorderFactory.createEmptyBorder(0, 3, 3, 3)));

		double bed = PrinterBambuP1S.P1S_BED_SIZE;
		minX = spinner(0, 0, bed, 1, v -> model.config.minX = v);
		maxX = spinner(0, 0, bed, 1, v -> model.config.maxX = v);
		minY = spinner(0, 0, bed, 1, v -> model.config.minY = v);
		maxY = spinner(0, 0, bed, 1, v -> model.config.maxY = v);
		zClearance = spinner(10, 1, 200, 1, v -> model.config.zClearance = v);
		acceleration = spinner(5000, 100, PrinterBambuP1S.P1S_MAX_ACCELERATION, 500, v -> model.config.acceleration = v);
		maxSpeed = spinner(300, 10, PrinterBambuP1S.P1S_MAX_SPEED, 10, v -> model.config.maxSpeed = v);
		minX.setToolTipText("Left boundary of the music area (absolute machine X, mm)");
		maxX.setToolTipText("Right boundary of the music area (absolute machine X, mm)");
		minY.setToolTipText("Front boundary of the music area (absolute machine Y, mm)");
		maxY.setToolTipText("Back boundary of the music area (absolute machine Y, mm)");
		zClearance.setToolTipText("Absolute Z after homing. The P1S bed moves down: keep the bed empty.");
		acceleration.setToolTipText("M204 acceleration during playback (P1S maximum 20000 mm/s²)");
		maxSpeed.setToolTipText("Notes that would need a faster move are played one octave lower");

		int row = 0;
		addRow(row++, "X min", minX, "X max", maxX);
		addRow(row++, "Y min", minY, "Y max", maxY);
		areaLabel = new JLabel();
		addRow(row++, "Area", areaLabel, "Z clearance", zClearance);
		addRow(row++, "Accel mm/s²", acceleration, "Max mm/s", maxSpeed);
		loudMode = new JCheckBox("Loud motors (default X/Y current, cog noise reduction off)", true);
		loudMode.setOpaque(false);
		loudMode.setToolTipText("<html>Adds M17 X1.2 Y1.2 (Bambu's default X/Y current: a previous print's end G-code lowers it)<br>"
				+ "and M982.2 S0 (turns off the motor noise reduction). Restored at the end.</html>");
		loudMode.addActionListener(e -> {
			if (loading || model == null) return;
			model.config.loudMode = loudMode.isSelected();
		});
		addWide(row++, loudMode);
		clearNotes = new JCheckBox("Clear notes (short gap between notes)", false);
		clearNotes.setOpaque(false);
		clearNotes.setToolTipText("Adds a 25 ms silence between back-to-back notes. The song length does not change.");
		clearNotes.addActionListener(e -> {
			if (loading || model == null) return;
			model.config.clearNotes = clearNotes.isSelected();
			MainWindow.INSTANCE.requestAnalysis();
		});
		addWide(row++, clearNotes);

		durationLabel = new JLabel("Open a song to estimate the playback duration");
		durationLabel.setFont(durationLabel.getFont().deriveFont(Font.BOLD));
		addWide(row++, durationLabel);
		validationLabel = new JLabel(" ");
		addWide(row++, validationLabel);

		JPanel buttons = new JPanel(new GridBagLayout());
		buttons.setBackground(Color.white);
		JButton reset = new JButton("P1S defaults");
		reset.setToolTipText("Restore 80 steps/mm, 28-228 mm boundaries, song speed 0.5, tone 1");
		reset.addActionListener(e -> resetDefaults());
		JButton calibration = new JButton("Calibration wizard...");
		calibration.setToolTipText("Step-by-step motor calibration: creates the test file, explains how to measure it, calculates and saves the values");
		calibration.addActionListener(e -> {
			if (model != null) new CalibrationWizard(MainWindow.INSTANCE, model, this).setVisible(true);
		});
		JButton loudness = new JButton("Loudness test...");
		loudness.setToolTipText("<html>The same phrase 4 times, 3 s pause between them:<br>1 = as is, 2 = motor current reset, "
				+ "3 = + noise reduction off, 4 = + one octave higher</html>");
		loudness.addActionListener(e -> MainWindow.INSTANCE.exportCalibrationDialog(true));
		GridBagConstraints bc = new GridBagConstraints();
		bc.insets = new Insets(0, 0, 0, 5);
		buttons.add(reset, bc);
		buttons.add(calibration, bc);
		buttons.add(loudness, bc);
		addWide(row++, buttons);

		note = new JLabel();
		note.setForeground(Color.GRAY);
		note.setFont(note.getFont().deriveFont(note.getFont().getSize2D() - 1f));
		note.setPreferredSize(new Dimension(300, 30));
		addWide(row++, note);
	}

	private JSpinner spinner(double value, double min, double max, double step, DoubleConsumer setter) {
		final JSpinner s = new JSpinner(new SpinnerNumberModel(value, min, max, step));
		s.setPreferredSize(new Dimension(75, 22));
		s.setMinimumSize(new Dimension(60, 22));
		s.addChangeListener(e -> {
			if (loading || model == null) return;
			setter.accept(((Number) s.getValue()).doubleValue());
			updateAreaLabel();
			MainWindow.INSTANCE.requestAnalysis();
		});
		return s;
	}

	private void addRow(int row, String l1, java.awt.Component c1, String l2, java.awt.Component c2) {
		GridBagConstraints c = new GridBagConstraints();
		c.insets = new Insets(2, 2, 2, 4);
		c.anchor = GridBagConstraints.WEST;
		c.gridy = row;
		c.gridx = 0;
		add(new JLabel(l1), c);
		c.gridx = 1;
		add(c1, c);
		c.gridx = 2;
		c.insets = new Insets(2, 12, 2, 4);
		add(new JLabel(l2), c);
		c.gridx = 3;
		c.insets = new Insets(2, 2, 2, 4);
		c.weightx = 1;
		add(c2, c);
	}

	private void addWide(int row, java.awt.Component comp) {
		GridBagConstraints c = new GridBagConstraints();
		c.insets = new Insets(3, 2, 2, 2);
		c.anchor = GridBagConstraints.WEST;
		c.fill = GridBagConstraints.HORIZONTAL;
		c.gridx = 0;
		c.gridy = row;
		c.gridwidth = 4;
		c.weightx = 1;
		add(comp, c);
	}

	/** Shows the model again (after the calibration wizard changed the motor values). */
	public void reloadModel() {
		if (model == null) return;
		ModelBambuP1S m = model;
		setModel(m);
		printerPanel.setPrinterModel(m);
		MainWindow.INSTANCE.requestAnalysis();
	}

	private void updateNote() {
		if (note == null || model == null) return;
		String status = model.calibrationStatus;
		note.setText("<html>" + (status == null || status.isEmpty()
				? "Motors not calibrated yet: 80 steps/mm and 28-228 mm are initial values. Use the Calibration wizard."
				: escape(status)) + " Generated files are never sent to the printer.</html>");
	}

	public void setModel(ModelBambuP1S model) {
		this.model = model;
		loading = true;
		try {
			minX.setValue(model.config.minX);
			maxX.setValue(model.config.maxX);
			minY.setValue(model.config.minY);
			maxY.setValue(model.config.maxY);
			zClearance.setValue(model.config.zClearance);
			acceleration.setValue(model.config.acceleration);
			maxSpeed.setValue(model.config.maxSpeed);
			loudMode.setSelected(model.config.loudMode);
			clearNotes.setSelected(model.config.clearNotes);
		} finally {
			loading = false;
		}
		updateAreaLabel();
		updateNote();
	}

	private void resetDefaults() {
		if (model == null) return;
		model.resetToDefaults();
		try {
			P1SSettingsStore.save(model, "");
		} catch (java.io.IOException ex) {
			ex.printStackTrace();
		}
		setModel(model);
		printerPanel.setPrinterModel(model); // refresh the motor steps/mm spinners
		MainWindow.INSTANCE.applySongDefaults(model);
		MainWindow.INSTANCE.requestAnalysis();
	}

	private void updateAreaLabel() {
		if (model == null) return;
		List<String> problems = model.config.check();
		areaLabel.setText(String.format(Locale.US, "%.0f × %.0f mm", model.config.maxX - model.config.minX, model.config.maxY - model.config.minY));
		areaLabel.setForeground(problems.isEmpty() ? Color.DARK_GRAY : ERROR_COLOR);
	}

	/** Shown while there is no song or while the analysis is running. */
	public void showMessage(String text) {
		durationLabel.setText(text);
		validationLabel.setText(" ");
	}

	public void showError(String text) {
		durationLabel.setText("Estimated playback: -");
		validationLabel.setForeground(ERROR_COLOR);
		validationLabel.setText("<html>" + escape(text) + "</html>");
	}

	public void showAnalysis(double totalSeconds, PrinterBambuP1S.Report report) {
		durationLabel.setText("Estimated playback: " + PrinterBambuP1S.formatDuration(totalSeconds) + " (+ homing)");
		StringBuilder sb = new StringBuilder("<html>");
		if (!report.isOk()) {
			validationLabel.setForeground(ERROR_COLOR);
			sb.append("&#10008; ").append(escape(String.join("; ", report.errors)));
		} else {
			validationLabel.setForeground(report.warnings.isEmpty() ? OK_COLOR : WARN_COLOR);
			sb.append("&#10004; ");
			if (report.moves > 0) {
				sb.append(String.format(Locale.US, "Moves stay inside X %.1f-%.1f, Y %.1f-%.1f mm; max %.1f mm/s; %d moves",
						report.minX, report.maxX, report.minY, report.maxY, report.maxSpeed, report.moves));
			} else {
				sb.append("No notes to play");
			}
			if (!report.warnings.isEmpty()) {
				sb.append("<br>").append(escape(String.join("; ", report.warnings)));
			}
		}
		sb.append("</html>");
		validationLabel.setText(sb.toString());
	}

	private static String escape(String s) {
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}
}
