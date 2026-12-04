package org.warp.midito3d.gui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Rectangle;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JEditorPane;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import org.warp.midito3d.gui.ModernDialog.ModernExtensionFilter;
import org.warp.midito3d.gui.printers.ModelBambuP1S;
import org.warp.midito3d.gui.printers.StandardPrinters;
import org.warp.midito3d.printers.GCodeOutput;
import org.warp.midito3d.printers.P1SCalibration;
import org.warp.midito3d.printers.P1SCalibrationMath;
import org.warp.midito3d.printers.P1SGCodeValidator;
import org.warp.midito3d.printers.PrinterBambuP1S;

/**
 * Beginner-friendly, step-by-step motor calibration for the Bambu Lab P1S (CoreXY motors A and B).
 * Generates the calibration G-code, explains how to run and measure it, computes and saves the
 * corrected steps/mm and repeats with a verification file until both motors play 440 Hz.
 */
public class CalibrationWizard extends JDialog {

	private static final long serialVersionUID = -4061234023457912311L;
	private static final String[] STEPS = {"Welcome", "Create the calibration file", "Put the file on the printer",
			"Prepare the tuner", "Play and measure", "Results", "Accuracy report"};
	private static final Color GREEN = new Color(0, 120, 40), ORANGE = new Color(170, 100, 0), RED = new Color(190, 0, 0);
	private static final int PAGE_FILE = 1, PAGE_TRANSFER = 2, PAGE_MEASURE = 4, PAGE_RESULTS = 5, PAGE_REPORT = 6;

	/** One calibration round: the values played and what was measured. */
	static final class Round {
		final int number;
		final double spmA, spmB;
		File file;
		double measA = Double.NaN, measB = Double.NaN;
		double newA, newB;
		boolean applied;

		Round(int number, double spmA, double spmB) {
			this.number = number;
			this.spmA = spmA;
			this.spmB = spmB;
		}

		boolean calibrated() {
			return P1SCalibrationMath.isCalibrated(measA) && P1SCalibrationMath.isCalibrated(measB);
		}
	}

	private final ModelBambuP1S model;
	private final P1SSettingsPanel settingsPanel;
	private final List<Round> rounds = new ArrayList<>();
	private final P1SCalibrationMath.SelfTest selfTest = P1SCalibrationMath.selfTest();
	private final boolean micAvailable = FrequencyDetector.isMicrophoneAvailable();

	private final CardLayout cards = new CardLayout();
	private final JPanel pages = new JPanel(cards);
	private int page = 0;
	private final JProgressBar progress = new JProgressBar(0, STEPS.length - 1);
	private final JLabel roundLabel = new JLabel();
	private final JButton back = new JButton("< Back");
	private final JButton next = new JButton("Next >");

	// page widgets
	private final JLabel welcomeValues = new JLabel();
	private final JLabel fileInfo = new JLabel(" ");
	private final List<JCheckBox> checklist = new ArrayList<>();
	private final JLabel countdown = new JLabel("Waiting for the cue tone...");
	private final JLabel countdownNext = new JLabel(" ");
	private final DefaultListModel<String> timelineModel = new DefaultListModel<>();
	private final JList<String> timeline = new JList<>(timelineModel);
	private final JCheckBox autoListen = new JCheckBox("Listen automatically with this computer's microphone during the measuring windows");
	private final JTextField fieldA = new JTextField(8), fieldB = new JTextField(8);
	private final JLabel hintA = new JLabel(" "), hintB = new JLabel(" ");
	private final JEditorPane results = html("");
	private final javax.swing.JTextArea report = new javax.swing.JTextArea();
	private Timer countdownTimer;
	private long countdownStart;
	private final List<Integer> listenedSegments = new ArrayList<>();
	private final List<List<Double>> micReadings = new ArrayList<>();

	public CalibrationWizard(JFrame owner, ModelBambuP1S model, P1SSettingsPanel settingsPanel) {
		super(owner, "P1S motor calibration wizard", false);
		this.model = model;
		this.settingsPanel = settingsPanel;
		micReadings.add(new ArrayList<>());
		micReadings.add(new ArrayList<>());
		micReadings.add(new ArrayList<>());
		rounds.add(new Round(1, model.getMotor(0).ppi, model.getMotor(1).ppi));

		JPanel top = new JPanel(new BorderLayout(5, 5));
		top.setBorder(BorderFactory.createEmptyBorder(8, 10, 4, 10));
		progress.setStringPainted(true);
		top.add(progress, BorderLayout.CENTER);
		top.add(roundLabel, BorderLayout.EAST);

		pages.add(page(welcomePage()), "0");
		pages.add(page(filePage()), "1");
		pages.add(page(transferPage()), "2");
		pages.add(page(tunerPage()), "3");
		pages.add(page(measurePage()), "4");
		pages.add(page(resultsPage()), "5");
		pages.add(page(reportPage()), "6");

		JPanel bottom = new JPanel(new BorderLayout());
		bottom.setBorder(BorderFactory.createEmptyBorder(4, 10, 8, 10));
		JButton reset = new JButton("Reset to defaults");
		reset.setToolTipText("Sets both motors back to " + StandardPrinters.BAMBU_P1S_DEFAULT_STEPS_PER_MM + " steps/mm, saves, and restarts the calibration");
		reset.addActionListener(e -> resetToDefaults());
		JButton help = new JButton("Tuner problems?");
		help.addActionListener(e -> showHarmonicsHelp());
		JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
		left.add(reset);
		left.add(javax.swing.Box.createHorizontalStrut(6));
		left.add(help);
		JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
		JButton close = new JButton("Close");
		close.addActionListener(e -> dispose());
		back.addActionListener(e -> go(page - 1));
		next.addActionListener(e -> onNext());
		right.add(back);
		right.add(next);
		right.add(close);
		bottom.add(left, BorderLayout.WEST);
		bottom.add(right, BorderLayout.EAST);

		getContentPane().setLayout(new BorderLayout());
		getContentPane().add(top, BorderLayout.NORTH);
		getContentPane().add(pages, BorderLayout.CENTER);
		getContentPane().add(bottom, BorderLayout.SOUTH);
		setSize(760, 640);
		setLocationRelativeTo(owner);
		addWindowListener(new java.awt.event.WindowAdapter() {
			@Override
			public void windowClosed(java.awt.event.WindowEvent e) {
				stopCountdown();
			}
		});
		go(0);
	}

	// ------------------------------------------------------------------ navigation

	private Round round() {
		return rounds.get(rounds.size() - 1);
	}

	private void go(int p) {
		if (p < 0 || p >= STEPS.length) return;
		page = p;
		cards.show(pages, Integer.toString(p));
		progress.setValue(p);
		progress.setString("Step " + (p + 1) + " of " + STEPS.length + ": " + STEPS[p]);
		roundLabel.setText("  Round " + round().number + "  ");
		if (p == 0) updateWelcome();
		if (p == PAGE_FILE) updateFileInfo();
		if (p == PAGE_MEASURE) prepareMeasurePage();
		if (p == PAGE_RESULTS) showResults();
		if (p == PAGE_REPORT) { report.setText(reportText()); report.setCaretPosition(0); }
		updateButtons();
	}

	private void onNext() {
		if (page == PAGE_RESULTS) {
			if (round().calibrated()) {
				go(PAGE_REPORT);
			} else {
				startNextRound();
			}
		} else {
			go(page + 1);
		}
	}

	private void updateButtons() {
		back.setEnabled(page > 0 && page != PAGE_REPORT);
		boolean ok = true;
		if (page == PAGE_FILE) ok = round().file != null;
		if (page == PAGE_TRANSFER) for (JCheckBox c : checklist) ok &= c.isSelected();
		if (page == PAGE_MEASURE) ok = parse(fieldA) > 0 && parse(fieldB) > 0;
		if (page == PAGE_REPORT) ok = false;
		next.setEnabled(ok);
		if (page == PAGE_RESULTS) {
			next.setText(round().calibrated() ? "Show accuracy report >" : "Start verification round " + (round().number + 1) + " >");
		} else {
			next.setText("Next >");
		}
	}

	private void startNextRound() {
		Round r = round();
		rounds.add(new Round(r.number + 1, r.newA, r.newB));
		fieldA.setText("");
		fieldB.setText("");
		go(PAGE_FILE);
	}

	// ------------------------------------------------------------------ pages

	private JComponent welcomePage() {
		JPanel p = column();
		p.add(html("<h2>Calibrate the P1S motors</h2>"
				+ "<p>Midi23D plays music by moving the two belt motors of your P1S (CoreXY motors <b>A</b> and <b>B</b>). "
				+ "To play the right notes it needs to know how many motor steps make one millimetre (<i>steps/mm</i>). "
				+ "This wizard measures it for you:</p>"
				+ "<ol><li>Midi23D creates a short G-code file that plays a 440 Hz tone (the note A) on motor A and on motor B.</li>"
				+ "<li>You run it on the printer and read the tone with a free tuner app on your phone.</li>"
				+ "<li>You type the two numbers here. Midi23D calculates, applies and saves the corrected values.</li>"
				+ "<li>A new file checks the result. Repeat until both motors are within ±" + fmt1(P1SCalibrationMath.TOLERANCE_HZ) + " Hz of 440 Hz (usually 1-2 rounds).</li></ol>"
				+ "<p><b>You need:</b> a microSD card (or Bambu Studio), your phone, about 5 minutes per round.</p>"
				+ "<p><b>Safe by design:</b> only the X/Y belt motors move. No heating, no filament, no Z or extruder tones, no buzzer. "
				+ "Midi23D never sends files to the printer: you start them yourself.</p>"
				+ "<p>Calibration does not depend on the song speed: the test tones use fixed real-time durations. "
				+ "Your song speed (0.5) and tone multiplier (1) are not changed.</p>"));
		p.add(welcomeValues);
		JLabel test = new JLabel("<html><b>Formula self-test:</b> " + (selfTest.passed ? "<font color='#007828'>PASS</font>" : "<font color='#be0000'>FAIL</font>")
				+ " - " + esc(selfTest.details).replace("\n", "<br>") + "</html>");
		test.setFont(test.getFont().deriveFont(test.getFont().getSize2D() - 1f));
		p.add(test);
		return p;
	}

	private void updateWelcome() {
		welcomeValues.setText(String.format(Locale.US, "<html><b>Current values:</b> motor A %s steps/mm, motor B %s steps/mm. %s</html>",
				fmt4(model.getMotor(0).ppi), fmt4(model.getMotor(1).ppi),
				model.calibrationStatus == null || model.calibrationStatus.isEmpty() ? "Not calibrated yet." : esc(model.calibrationStatus)));
	}

	private JComponent filePage() {
		JPanel p = column();
		p.add(html("<h2>Create the calibration file</h2>"
				+ "<p>Click <b>Save calibration file</b> and save it where you can find it (for example your Downloads folder, "
				+ "or directly on the printer's microSD card).</p>"
				+ "<p>The file homes the printer (cold, no bed leveling), lowers the bed 10 mm, moves the toolhead to the centre and then plays:</p>"
				+ "<ul><li>a short <b>cue tone</b> (toolhead slides left/right) - this starts the countdown in the next steps,</li>"
				+ "<li><b>motor A</b> alone, 440 Hz, 8 s - then <b>motor B</b> alone, 440 Hz, 8 s,</li>"
				+ "<li>both again (a second chance to measure), with 4 s pauses in between.</li></ul>"
				+ "<p>From the cue tone to the end it takes about 1 minute (plus homing).</p>"));
		JButton save = new JButton("Save calibration file...");
		save.addActionListener(e -> saveCalibrationFile());
		JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
		row.setOpaque(false);
		row.add(save);
		p.add(row);
		p.add(fileInfo);
		return p;
	}

	private void updateFileInfo() {
		Round r = round();
		if (r.file == null) {
			fileInfo.setText(String.format(Locale.US, "<html>Round %d uses motor A <b>%s</b> and motor B <b>%s</b> steps/mm.%s</html>",
					r.number, fmt4(r.spmA), fmt4(r.spmB), r.number > 1 ? " This file verifies the corrected values." : ""));
		}
	}

	private void saveCalibrationFile() {
		final Round r = round();
		ModernDialog diag = new ModernDialog();
		diag.setTitle("Save P1S calibration file (round " + r.number + ")");
		diag.setDefaultFileName("P1S_calibration_round" + r.number + ".gcode");
		diag.setExtensions(new ModernExtensionFilter("G-CODE files", "*.gcode"), new ModernExtensionFilter("All files", "*.*"));
		File f = diag.showSaveDialog((JFrame) getOwner());
		if (f == null) return;
		if (!f.getName().contains(".")) f = new File(f.getParentFile(), f.getName() + ".gcode");
		saveCalibrationFileTo(f);
	}

	/** Writes, checks and remembers the calibration file of the current round. */
	void saveCalibrationFileTo(File f) {
		final Round r = round();
		try {
			PrinterBambuP1S.Config cfg = model.config.copy();
			PrinterBambuP1S printer = new PrinterBambuP1S(new org.warp.midito3d.printers.Motor(r.spmA), new org.warp.midito3d.printers.Motor(r.spmB), cfg);
			PrinterBambuP1S.Report rep = P1SCalibration.write(printer, new GCodeOutput(f));
			P1SGCodeValidator.Result v = P1SGCodeValidator.validate(f, cfg, r.spmA, r.spmB);
			if (rep.foldedNotes > 0) {
				fileInfo.setText("<html><font color='#be0000'>These steps/mm values are too small: 440 Hz would need a move faster than the speed limit. "
						+ "Use Reset to defaults and measure again.</font></html>");
				return;
			}
			if (!v.isOk()) {
				fileInfo.setText("<html><font color='#be0000'>The file did not pass validation: " + esc(String.join("; ", v.errors)) + "</font></html>");
				return;
			}
			r.file = f;
			fileInfo.setText(String.format(Locale.US, "<html><font color='#007828'>&#10004; Saved:</font> <b>%s</b><br>"
					+ "Checked: only X/Y moves inside X %.0f-%.0f / Y %.0f-%.0f mm, no heating, no extrusion, no buzzer. Playback about %s after homing.<br>"
					+ "Steps/mm in this file: motor A %s, motor B %s.</html>",
					esc(f.getAbsolutePath()), cfg.minX, cfg.maxX, cfg.minY, cfg.maxY,
					PrinterBambuP1S.formatDuration(rep.totalDuration), fmt4(r.spmA), fmt4(r.spmB)));
		} catch (IOException | RuntimeException ex) {
			fileInfo.setText("<html><font color='#be0000'>Could not save the file: " + esc(ex.toString()) + "</font></html>");
		}
		updateButtons();
	}

	private JComponent transferPage() {
		JPanel p = column();
		p.add(html("<h2>Put the file on the printer and start it</h2>"
				+ "<p><b>Midi23D never sends anything to the printer.</b> You copy and start the file yourself:</p>"
				+ "<p><b>Option 1 - microSD card (recommended)</b></p>"
				+ "<ol><li>Take the microSD card out of the printer and put it in your computer (card reader).</li>"
				+ "<li>Copy the calibration file (<i>P1S_calibration_round" + "N.gcode</i>) to the main folder of the card.</li>"
				+ "<li>Eject the card safely and put it back into the printer.</li>"
				+ "<li>On the printer screen open the microSD card file list, select the file and start it.</li></ol>"
				+ "<p>If the printer does not show the file, use option 2.</p>"
				+ "<p><b>Option 2 - Bambu Studio</b>: drag the .gcode file into Bambu Studio; it opens in the G-code preview. "
				+ "If your Studio version offers Print/Send for it, send it to your P1S. (Not every Studio/firmware version allows this; "
				+ "the microSD card always works for plain G-code files on printers that list them.)</p>"
				+ "<p><b>What you will hear:</b> about a minute of normal homing noises, the bed lowers a little, the toolhead goes to the centre, "
				+ "a few seconds of silence, then the <b>cue tone</b>. Don't start the file yet if your phone is not ready - "
				+ "go through the next step first. Tick everything below when it is true:</p>"));
		String[] items = {"The bed is empty (the bed only goes down 10 mm)",
				"The front door is open and the top lid is lifted, so the phone can hear the motors",
				"The printer speed mode is Standard (other speed modes change the pitch)",
				"I know how to start the file on the printer (option 1 or 2 above)"};
		for (String s : items) {
			JCheckBox c = new JCheckBox(s);
			c.setOpaque(false);
			c.addItemListener(e -> updateButtons());
			checklist.add(c);
			p.add(c);
		}
		return p;
	}

	private JComponent tunerPage() {
		JPanel p = column();
		p.add(html("<h2>Prepare your Samsung phone</h2>"
				+ "<p>Install one of these free apps from the <b>Google Play Store</b> on your Samsung phone:</p>"
				+ "<ul><li><b>gStrings</b> - a chromatic tuner that shows the note <i>and the exact frequency in Hz</i>. Easiest for this wizard.</li>"
				+ "<li><b>Spectroid</b> - a spectrum analyzer that shows all frequencies as a graph. Use it when the tuner jumps around (harmonics).</li></ul>"
				+ "<p>Any chromatic tuner that shows Hz works. Guitar tuners that only show string names do not.</p>"
				+ "<p><b>Settings:</b> leave the reference pitch at <b>A4 = 440 Hz</b> (the default) and allow microphone access.</p>"
				+ "<p><b>Where to hold the phone:</b> 10-20 cm from the printer, near the top rear corners where the two X/Y motors are, "
				+ "never touching moving parts. Keep the room quiet; Midi23D turns the printer fans off.</p>"
				+ "<p><b>What to read:</b> the <b>Hz number</b> (for example <i>437.6 Hz</i>), not just the note name. "
				+ "Wait 2-3 seconds for a steady value. Each motor plays twice: if the two readings differ, use the average.</p>"
				+ "<p><b>Computer microphone (optional):</b> " + (micAvailable
						? "a microphone was found on this computer. If the computer is near the printer, the wizard can listen by itself during the measuring windows and list the frequencies it finds."
						: "no microphone was found on this computer, so use your phone.") + "</p>"
				+ harmonicsHtml()));
		return p;
	}

	private JComponent measurePage() {
		JPanel p = column();
		p.add(html("<h2>Play the file and measure</h2>"
				+ "<ol><li>Start the calibration file on the printer. Homing takes about a minute.</li>"
				+ "<li>When you hear the short <b>cue tone</b> (the toolhead slides left/right), click <b>I hear the cue tone</b>. "
				+ "The countdown below then tells you exactly when to measure.</li>"
				+ "<li>Motor A plays while the toolhead slides on the <b>front-left &#8596; back-right</b> diagonal; "
				+ "motor B plays on the <b>back-left &#8596; front-right</b> diagonal. Each plays twice, 8 s each.</li>"
				+ "<li>Type the Hz values you read. The countdown is only a help: you can also type the values without it.</li></ol>"));
		JButton cue = new JButton("I hear the cue tone - start countdown");
		cue.addActionListener(e -> startCountdown());
		JButton stop = new JButton("Stop countdown");
		stop.addActionListener(e -> { stopCountdown(); countdown.setText("Countdown stopped."); });
		JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
		row.setOpaque(false);
		row.add(cue);
		row.add(javax.swing.Box.createHorizontalStrut(6));
		row.add(stop);
		p.add(row);
		countdown.setFont(countdown.getFont().deriveFont(Font.BOLD, countdown.getFont().getSize2D() + 5f));
		p.add(countdown);
		p.add(countdownNext);
		timeline.setVisibleRowCount(5);
		timeline.setEnabled(false);
		JScrollPane tl = new JScrollPane(timeline);
		tl.setPreferredSize(new Dimension(600, 95));
		tl.setAlignmentX(LEFT_ALIGNMENT);
		p.add(tl);
		autoListen.setOpaque(false);
		autoListen.setEnabled(micAvailable);
		if (!micAvailable) autoListen.setText(autoListen.getText() + " (no microphone found)");
		p.add(autoListen);
		p.add(measureRow("Motor A measured (Hz):", fieldA, hintA, 1));
		p.add(measureRow("Motor B measured (Hz):", fieldB, hintB, 2));
		return p;
	}

	private JComponent measureRow(String label, JTextField field, JLabel hint, int motor) {
		JPanel box = new JPanel(new GridBagLayout());
		box.setOpaque(false);
		box.setAlignmentX(LEFT_ALIGNMENT);
		GridBagConstraints c = new GridBagConstraints();
		c.insets = new Insets(4, 0, 2, 6);
		c.anchor = GridBagConstraints.WEST;
		JLabel l = new JLabel(label);
		l.setPreferredSize(new Dimension(160, 22));
		box.add(l, c);
		box.add(field, c);
		JButton half = new JButton("÷2");
		half.setToolTipText("The tuner read a harmonic one octave too high: divide by 2");
		half.addActionListener(e -> scaleField(field, 0.5));
		JButton dbl = new JButton("×2");
		dbl.setToolTipText("The tuner read one octave too low: multiply by 2");
		dbl.addActionListener(e -> scaleField(field, 2));
		JButton mic = new JButton("Listen now (PC mic)");
		mic.setEnabled(micAvailable);
		mic.setToolTipText("Records 4 seconds with this computer's microphone. Use it while this motor is playing.");
		mic.addActionListener(e -> listen(motor, 4));
		box.add(half, c);
		box.add(dbl, c);
		c.weightx = 1;
		box.add(mic, c);
		c.gridy = 1;
		c.gridx = 0;
		c.gridwidth = 6;
		c.weightx = 1;
		c.fill = GridBagConstraints.HORIZONTAL;
		hint.setForeground(ORANGE);
		box.add(hint, c);
		field.getDocument().addDocumentListener(new DocumentListener() {
			@Override public void insertUpdate(DocumentEvent e) { onFieldChanged(field, hint); }
			@Override public void removeUpdate(DocumentEvent e) { onFieldChanged(field, hint); }
			@Override public void changedUpdate(DocumentEvent e) { onFieldChanged(field, hint); }
		});
		return box;
	}

	private void onFieldChanged(JTextField field, JLabel hint) {
		double v = parse(field);
		if (field.getText().trim().isEmpty()) {
			hint.setText(" ");
		} else if (v <= 0) {
			hint.setForeground(RED);
			hint.setText("Type a number in Hz, for example 437.6");
		} else {
			String h = P1SCalibrationMath.harmonicHint(v);
			if (h != null) {
				hint.setForeground(ORANGE);
				hint.setText("<html>" + esc(h) + "</html>");
			} else {
				hint.setForeground(P1SCalibrationMath.isCalibrated(v) ? GREEN : Color.DARK_GRAY);
				hint.setText(String.format(Locale.US, "%+.1f Hz (%+.1f cents) from 440 Hz%s", v - 440, P1SCalibrationMath.cents(v, 440),
						P1SCalibrationMath.isCalibrated(v) ? " - within tolerance" : ""));
			}
		}
		updateButtons();
	}

	private void scaleField(JTextField field, double factor) {
		double v = parse(field);
		if (v > 0) field.setText(fmt2(v * factor));
	}

	private void prepareMeasurePage() {
		if (timelineModel.isEmpty()) {
			double t = 0;
			for (P1SCalibration.Segment s : P1SCalibration.schedule()) {
				timelineModel.addElement(String.format(Locale.US, "%5.1f s   %s (%.0f s)", t, s.label, s.seconds));
				t += s.seconds;
			}
		}
	}

	private void startCountdown() {
		stopCountdown();
		listenedSegments.clear();
		countdownStart = System.nanoTime() - 500_000_000L; // the cue started a moment before the click
		countdownTimer = new Timer(100, e -> tickCountdown());
		countdownTimer.start();
		tickCountdown();
	}

	private void stopCountdown() {
		if (countdownTimer != null) countdownTimer.stop();
		countdownTimer = null;
	}

	private void tickCountdown() {
		double elapsed = (System.nanoTime() - countdownStart) / 1e9;
		List<P1SCalibration.Segment> seq = P1SCalibration.schedule();
		double t = 0;
		for (int i = 0; i < seq.size(); i++) {
			P1SCalibration.Segment s = seq.get(i);
			if (elapsed < t + s.seconds) {
				double left = t + s.seconds - elapsed;
				countdown.setForeground(s.measure > 0 ? GREEN : Color.DARK_GRAY);
				countdown.setText(String.format(Locale.US, "%s %s - %.0f s left", s.measure > 0 ? "NOW:" : "", s.label, Math.ceil(left)));
				countdownNext.setText(i + 1 < seq.size() ? "Next: " + seq.get(i + 1).label : " ");
				timeline.setSelectedIndex(i);
				timeline.ensureIndexIsVisible(i);
				if (s.measure > 0 && autoListen.isSelected() && !listenedSegments.contains(i) && elapsed - t >= 1.5 && left >= 4.5) {
					listenedSegments.add(i);
					listen(s.measure, 4);
				}
				return;
			}
			t += s.seconds;
		}
		countdown.setForeground(Color.DARK_GRAY);
		countdown.setText("Finished - type your readings below and click Next.");
		countdownNext.setText(" ");
		stopCountdown();
	}

	/** Records with the computer microphone in the background and fills the field of that motor. */
	private void listen(final int motor, final double seconds) {
		final JLabel hint = motor == 1 ? hintA : hintB;
		final JTextField field = motor == 1 ? fieldA : fieldB;
		hint.setForeground(Color.DARK_GRAY);
		hint.setText("Listening with the computer microphone for " + fmt1(seconds) + " s...");
		Thread th = new Thread(() -> {
			final FrequencyDetector.Result r = FrequencyDetector.listen(seconds, P1SCalibrationMath.TARGET_HZ);
			SwingUtilities.invokeLater(() -> {
				if (r.error != null) {
					hint.setForeground(RED);
					hint.setText(r.error);
					return;
				}
				List<Double> readings = micReadings.get(motor);
				readings.add(r.best);
				// average the readings that agree with the latest one (within 1 %)
				double sum = 0;
				int n = 0;
				for (double v : readings) {
					if (Math.abs(v / r.best - 1) < 0.01) { sum += v; n++; }
				}
				field.setText(fmt2(sum / n));
				StringBuilder sb = new StringBuilder("<html>Microphone (level " + Math.round(r.level * 100) + "%): peaks ");
				for (FrequencyDetector.Peak pk : r.peaks) {
					sb.append(String.format(Locale.US, "%s%.1f Hz (%d%%) ", pk.hz == r.best ? "<b>" : "", pk.hz, Math.round(pk.strength * 100)))
							.append(pk.hz == r.best ? "</b>" : "");
				}
				sb.append("<br>Used ").append(fmt2(r.best)).append(" Hz (").append(n).append(n == 1 ? " reading" : " readings averaged")
						.append("). If another peak is the real tone, type it instead.</html>");
				hint.setForeground(Color.DARK_GRAY);
				hint.setText(sb.toString());
				updateButtons();
			});
		}, "Midi23D microphone");
		th.setDaemon(true);
		th.start();
	}

	private JComponent resultsPage() {
		JPanel p = column();
		p.add(results);
		return p;
	}

	private void showResults() {
		stopCountdown();
		Round r = round();
		r.measA = parse(fieldA);
		r.measB = parse(fieldB);
		boolean okA = P1SCalibrationMath.isCalibrated(r.measA), okB = P1SCalibrationMath.isCalibrated(r.measB);
		// keep a motor that is already within tolerance, correct the other one
		r.newA = okA ? r.spmA : P1SCalibrationMath.correctedStepsPerMm(r.spmA, r.measA);
		r.newB = okB ? r.spmB : P1SCalibrationMath.correctedStepsPerMm(r.spmB, r.measB);
		{ // re-applied every time, so corrected readings (Back, edit, Next) are taken into account
			double ratioA = r.newA / r.spmA, ratioB = r.newB / r.spmB;
			if (ratioA < 0.6 || ratioA > 1.67 || ratioB < 0.6 || ratioB > 1.67) {
				int answer = JOptionPane.showConfirmDialog(this, String.format(Locale.US,
						"The readings change the values a lot (A ×%.2f, B ×%.2f).%nThis can happen when the tuner reads a harmonic.%n%n"
								+ "Apply them anyway? Choose No to go back and check the readings.", ratioA, ratioB),
						"Big change", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
				if (answer != JOptionPane.YES_OPTION) {
					SwingUtilities.invokeLater(() -> go(PAGE_MEASURE));
					return;
				}
			}
			apply(r);
		}
		StringBuilder sb = new StringBuilder("<h2>Results of round " + r.number + "</h2>");
		sb.append("<table cellpadding='4' border='1' style='border-collapse:collapse'>")
				.append("<tr><th></th><th>steps/mm played</th><th>measured</th><th>error</th><th>new steps/mm</th></tr>");
		sb.append(resultRow("Motor A", r.spmA, r.measA, r.newA, okA));
		sb.append(resultRow("Motor B", r.spmB, r.measB, r.newB, okB));
		sb.append("</table>");
		sb.append("<p><b>Formula</b> (for each motor): new steps/mm = steps/mm played × measured Hz ÷ 440<br>");
		sb.append(String.format(Locale.US, "Motor A: %s × %s ÷ 440 = %s%s<br>Motor B: %s × %s ÷ 440 = %s%s</p>",
				fmt4(r.spmA), fmt2(r.measA), fmt4(P1SCalibrationMath.correctedStepsPerMm(r.spmA, r.measA)), okA ? " (already within tolerance: kept)" : "",
				fmt4(r.spmB), fmt2(r.measB), fmt4(P1SCalibrationMath.correctedStepsPerMm(r.spmB, r.measB)), okB ? " (already within tolerance: kept)" : ""));
		if (r.calibrated()) {
			sb.append("<p><font color='#007828'><b>&#10004; Both motors are within ±" + fmt1(P1SCalibrationMath.TOLERANCE_HZ)
					+ " Hz of 440 Hz. Calibration finished!</b></font> The values were saved. Click <b>Show accuracy report</b>.</p>");
		} else {
			sb.append("<p><b>The new values were applied to Midi23D and saved.</b> Now check them with a verification round: "
					+ "click <b>Start verification round " + (r.number + 1) + "</b>, save the new file and measure it the same way.</p>");
			if (r.number >= 3) {
				sb.append("<p><font color='#aa6400'>Several rounds already. If the values jump around, the readings are probably not steady: "
						+ "see <b>Tuner problems?</b>, use the average of both passes, or try the computer microphone.</font></p>");
			}
		}
		sb.append("<p style='color:gray'>Saved in ").append(esc(P1SSettingsStore.file().getAbsolutePath())).append("</p>");
		results.setText("<html><body style='font-family:Segoe UI, sans-serif; font-size:11pt'>" + sb + "</body></html>");
		results.setCaretPosition(0);
	}

	private String resultRow(String name, double played, double measured, double newValue, boolean ok) {
		return String.format(Locale.US, "<tr><td><b>%s</b></td><td>%s</td><td>%s Hz</td><td><font color='%s'>%+.2f Hz (%+.1f cents)</font></td><td><b>%s</b></td></tr>",
				name, fmt4(played), fmt2(measured), ok ? "#007828" : "#aa6400", measured - 440, P1SCalibrationMath.cents(measured, 440), fmt4(newValue));
	}

	private void apply(Round r) {
		model.getMotor(0).ppi = r.newA;
		model.getMotor(1).ppi = r.newB;
		String status = r.calibrated()
				? String.format(Locale.US, "Calibrated %s: motor A %+.2f Hz, motor B %+.2f Hz from 440 Hz (round %d).",
						new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date()), r.measA - 440, r.measB - 440, r.number)
				: String.format(Locale.US, "Calibration in progress: round %d corrected the values, verification pending.", r.number);
		try {
			P1SSettingsStore.save(model, status);
		} catch (IOException e) {
			JOptionPane.showMessageDialog(this, "The values were applied but could not be saved:\n" + e, "Save failed", JOptionPane.WARNING_MESSAGE);
		}
		r.applied = true;
		settingsPanel.reloadModel();
	}

	private JComponent reportPage() {
		JPanel p = column();
		p.add(html("<h2>Accuracy report</h2>"));
		report.setEditable(false);
		report.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
		JScrollPane rs = new JScrollPane(report);
		rs.setPreferredSize(new Dimension(700, 400));
		p.add(rs);
		JButton save = new JButton("Save report...");
		save.addActionListener(e -> saveReport());
		JButton finish = new JButton("Finish");
		finish.addActionListener(e -> dispose());
		JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
		row.setOpaque(false);
		row.add(save);
		row.add(javax.swing.Box.createHorizontalStrut(6));
		row.add(finish);
		p.add(row);
		return p;
	}

	/** Plain-text accuracy report (also shown in the wizard). */
	String reportText() {
		StringBuilder sb = new StringBuilder();
		Round last = null;
		for (Round r : rounds) if (!Double.isNaN(r.measA) && !Double.isNaN(r.measB)) last = r;
		sb.append("Midi23D - Bambu Lab P1S motor calibration report\n");
		sb.append("Date: ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date())).append("\n\n");
		sb.append(String.format(Locale.US, "Final steps/mm: motor A (X) %s, motor B (Y) %s%n", fmt4(model.getMotor(0).ppi), fmt4(model.getMotor(1).ppi)));
		sb.append(String.format(Locale.US, "Target: 440 Hz, tolerance ±%s Hz (±%.1f cents)%n%n", fmt1(P1SCalibrationMath.TOLERANCE_HZ),
				P1SCalibrationMath.cents(440 + P1SCalibrationMath.TOLERANCE_HZ, 440)));
		sb.append("Round | steps/mm A | measured A | error A            | steps/mm B | measured B | error B\n");
		sb.append("------+------------+------------+--------------------+------------+------------+-------------------\n");
		for (Round r : rounds) {
			if (Double.isNaN(r.measA) || Double.isNaN(r.measB)) continue;
			sb.append(String.format(Locale.US, "%5d | %10s | %7s Hz | %+6.2f Hz %+6.1f c | %10s | %7s Hz | %+6.2f Hz %+6.1f c%n",
					r.number, fmt4(r.spmA), fmt2(r.measA), r.measA - 440, P1SCalibrationMath.cents(r.measA, 440),
					fmt4(r.spmB), fmt2(r.measB), r.measB - 440, P1SCalibrationMath.cents(r.measB, 440)));
		}
		sb.append("\n");
		if (last != null) {
			sb.append(String.format(Locale.US, "Final accuracy (round %d): motor A %+.2f Hz (%+.1f cents), motor B %+.2f Hz (%+.1f cents) -> %s%n",
					last.number, last.measA - 440, P1SCalibrationMath.cents(last.measA, 440), last.measB - 440, P1SCalibrationMath.cents(last.measB, 440),
					last.calibrated() ? "CALIBRATED" : "NOT YET WITHIN TOLERANCE"));
		}
		sb.append("\nFormula: new steps/mm = steps/mm played x measured Hz / 440\n");
		sb.append("Formula self-test with the real G-code generator: ").append(selfTest.passed ? "PASS" : "FAIL").append("\n");
		sb.append(selfTest.details).append("\n\n");
		sb.append("Calibration is independent of the song speed (fixed real-time test tones).\n");
		sb.append("Song speed default 0.5 and tone multiplier 1 were not changed.\n");
		sb.append("Values saved in: ").append(P1SSettingsStore.file().getAbsolutePath()).append("\n");
		return sb.toString();
	}

	private void saveReport() {
		ModernDialog diag = new ModernDialog();
		diag.setTitle("Save calibration report");
		diag.setDefaultFileName("P1S_calibration_report.txt");
		diag.setExtensions(new ModernExtensionFilter("Text files", "*.txt"), new ModernExtensionFilter("All files", "*.*"));
		File f = diag.showSaveDialog((JFrame) getOwner());
		if (f == null) return;
		if (!f.getName().contains(".")) f = new File(f.getParentFile(), f.getName() + ".txt");
		try {
			Files.write(f.toPath(), reportText().replace("\n", System.lineSeparator()).getBytes(StandardCharsets.UTF_8));
			JOptionPane.showMessageDialog(this, "Report saved:\n" + f.getAbsolutePath());
		} catch (IOException e) {
			JOptionPane.showMessageDialog(this, "Could not save the report:\n" + e, "Error", JOptionPane.ERROR_MESSAGE);
		}
	}

	private void resetToDefaults() {
		int answer = JOptionPane.showConfirmDialog(this, "Set both motors back to " + StandardPrinters.BAMBU_P1S_DEFAULT_STEPS_PER_MM
				+ " steps/mm, save, and start the calibration again from round 1?", "Reset to defaults", JOptionPane.OK_CANCEL_OPTION);
		if (answer != JOptionPane.OK_OPTION) return;
		resetToDefaultsNow();
	}

	/** Resets without asking (used by the confirmation above and by tests). */
	void resetToDefaultsNow() {
		stopCountdown();
		model.getMotor(0).ppi = StandardPrinters.BAMBU_P1S_DEFAULT_STEPS_PER_MM;
		model.getMotor(1).ppi = StandardPrinters.BAMBU_P1S_DEFAULT_STEPS_PER_MM;
		try {
			P1SSettingsStore.save(model, "");
		} catch (IOException e) {
			e.printStackTrace();
		}
		settingsPanel.reloadModel();
		rounds.clear();
		rounds.add(new Round(1, model.getMotor(0).ppi, model.getMotor(1).ppi));
		fieldA.setText("");
		fieldB.setText("");
		for (List<Double> l : micReadings) l.clear();
		go(0);
	}

	private void showHarmonicsHelp() {
		JEditorPane pane = html(harmonicsHtml());
		JScrollPane sp = new JScrollPane(pane);
		sp.setPreferredSize(new Dimension(560, 380));
		JOptionPane.showMessageDialog(this, sp, "Tuner problems and harmonics", JOptionPane.INFORMATION_MESSAGE);
	}

	private static String harmonicsHtml() {
		return "<h3>If the tuner shows a strange value or no note</h3><ul>"
				+ "<li><b>About 880, 1320 or 1760 Hz (note A5, E6 or A6):</b> the tuner caught a <i>harmonic</i> (2, 3 or 4 times the real tone). "
				+ "Look for the lowest steady value. In Spectroid it is the lowest tall peak that appears only while the motor plays. "
				+ "If you are sure it is 2×, type the value and press <b>÷2</b>.</li>"
				+ "<li><b>About 220 or 110 Hz (A3, A2):</b> the tuner chose a lower octave. Check in Spectroid whether there is a strong peak near 440 Hz; "
				+ "if not, keep the value - if you are sure it is half, press <b>×2</b>.</li>"
				+ "<li><b>A very low value (20-60 Hz) or one unrelated to 440:</b> some stepper drivers are loudest at a fraction of the step rate. "
				+ "Measure the second pass too: if you get the same value again, enter it - the formula still works (the wizard warns about big changes).</li>"
				+ "<li><b>The needle jumps or no note appears:</b> hold the phone closer to the top rear of the printer, keep <i>Loud motors</i> on, "
				+ "silence the room, measure during the second pass, or use the computer microphone (it lists all the peaks it hears).</li>"
				+ "<li><b>The two passes give different values:</b> use the average. Differences under 1 Hz are normal.</li>"
				+ "<li><b>Every round gives very different values:</b> the readings are not reliable yet. Use <b>Reset to defaults</b> and start again, "
				+ "always with the same app and the same phone position.</li></ul>";
	}

	// ------------------------------------------------------------------ helpers

	private static JComponent page(JComponent content) {
		for (Component c : content.getComponents()) {
			if (c instanceof JComponent) ((JComponent) c).setAlignmentX(LEFT_ALIGNMENT);
		}
		JScrollPane sp = new JScrollPane(content);
		sp.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
		sp.setBorder(BorderFactory.createEmptyBorder());
		sp.getVerticalScrollBar().setUnitIncrement(16);
		return sp;
	}

	/** A page that always has the width of the window, so the text wraps instead of being cut. */
	private static final class PagePanel extends JPanel implements Scrollable {
		private static final long serialVersionUID = 1L;

		@Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
		@Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 16; }
		@Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return r.height; }
		@Override public boolean getScrollableTracksViewportWidth() { return true; }
		@Override public boolean getScrollableTracksViewportHeight() { return false; }
	}

	private static JPanel column() {
		JPanel p = new PagePanel();
		p.setLayout(new javax.swing.BoxLayout(p, javax.swing.BoxLayout.Y_AXIS));
		p.setBorder(BorderFactory.createEmptyBorder(4, 12, 8, 12));
		p.setBackground(Color.white);
		return p;
	}

	private static JEditorPane html(String body) {
		JEditorPane p = new JEditorPane("text/html", "<html><body style='font-family:Segoe UI, sans-serif; font-size:11pt'>" + body + "</body></html>");
		p.setEditable(false);
		p.setOpaque(false);
		p.setAlignmentX(LEFT_ALIGNMENT);
		return p;
	}

	static double parse(JTextField f) {
		try {
			double v = Double.parseDouble(f.getText().trim().replace(',', '.').replaceAll("(?i)\\s*hz$", ""));
			return v > 0 && v < P1SCalibrationMath.MAX_MEASURABLE_HZ ? v : -1;
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	private static String esc(String s) {
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	private static String fmt1(double v) {
		return String.format(Locale.US, "%.1f", v);
	}

	private static String fmt2(double v) {
		return String.format(Locale.US, "%.2f", v);
	}

	private static String fmt4(double v) {
		String s = String.format(Locale.US, "%.4f", v);
		return s.replaceAll("0+$", "").replaceAll("\\.$", "");
	}

	// test hooks
	void setMeasurements(double a, double b) {
		fieldA.setText(fmt2(a));
		fieldB.setText(fmt2(b));
	}

	void goTo(int p) {
		go(p);
	}

	Round currentRound() {
		return round();
	}

	void setRoundFile(File f) {
		round().file = f;
	}
}
