package org.warp.midito3d.gui;

import java.awt.Color;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Image;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.UnsupportedFlavorException;
import javax.swing.TransferHandler;
import java.awt.Insets;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.sound.midi.InvalidMidiDataException;
import javax.sound.sampled.UnsupportedAudioFileException;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineEvent;
import javax.swing.JCheckBox;
import javax.swing.JScrollPane;
import org.warp.midito3d.music.PartSelectable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.WindowConstants;

import org.warp.midito3d.FilenameUtils;
import org.warp.midito3d.Midi23D;
import org.warp.midito3d.gui.printers.ModelBambuP1S;
import org.warp.midito3d.gui.printers.PrinterModel;
import org.warp.midito3d.gui.printers.PrinterModelArea;
import org.warp.midito3d.music.Music;
import org.warp.midito3d.music.midi.MidiParser;
import org.warp.midito3d.music.mp3.Mp3Parser;
import org.warp.midito3d.gui.ModernDialog.ModernExtensionFilter;
import org.warp.midito3d.printers.GCodeOutput;
import org.warp.midito3d.printers.P1SCalibration;
import org.warp.midito3d.printers.P1SGCodeValidator;
import org.warp.midito3d.printers.Printer;
import org.warp.midito3d.printers.PrinterBambuP1S;

import javazoom.jl.decoder.BitstreamException;
import javazoom.jl.decoder.DecoderException;


public class MainWindow extends JFrame {
	
	private static final long serialVersionUID = -3506064352026393354L;
	
	static MainWindow INSTANCE;
	public SongPanel songPanel;

	public PrinterModel printerModel;
	public PrinterModelArea printerModelArea;
	public Music music;
	public JButton exportBtn;
	P1SSettingsPanel p1sPanel;
	private final JButton tracksBtn = new JButton("Tracks...");
	private final JButton previewBtn = new JButton("Play test");
	private javax.sound.sampled.Clip previewClip;
	private volatile int previewGeneration = 0;
	private JPanel mainPanel;

	/** Every generation (estimate or export) runs here, one at a time: the song object is not thread safe. */
	private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Midi23D worker");
		t.setDaemon(true);
		return t;
	});
	/** Debounces the analysis while the user edits the settings. */
	private final Timer analysisTimer = new Timer(500, e -> runAnalysis());
	private int analysisGeneration = 0;
	
	public MainWindow() {
		INSTANCE = this;
		
		try {
			this.setIconImage(ImageIO.read(this.getClass().getClassLoader().getResource("3DPrinter128.png")));
		} catch (IOException e1) {
			e1.printStackTrace();
		}
		this.setTitle("Midi23D");
		this.setLayout(new GridLayout(1, 1));
		
		GridBagConstraints c = new GridBagConstraints();
		
		analysisTimer.setRepeats(false);
		mainPanel = new JPanel(new GridBagLayout());
		
		JPanel leftPanel = new JPanel(new GridBagLayout());
		JPanel rightPanel = new JPanel(new GridBagLayout());

		JLabel leftPanelName = new JLabel("Input song (drag a MIDI file here)");
		songPanel = new OpenSongPanel();
		JButton openMidiButton = new JButton("Open...");
		exportBtn = new JButton("Export...");

		JLabel rightPanelName = new JLabel("Printer settings");
		PrinterPanel printerPanel = new PrinterPanel();
		
		this.add(mainPanel);

		c.insets = new Insets(0,0,0,0);
		c.fill = GridBagConstraints.BOTH;
		c.weightx = 1.5;
		c.weighty = 1;
		c.gridx = 0;
		c.gridy = 0;
		mainPanel.add(leftPanel,c);
		c.insets = new Insets(0,0,0,0);
		c.fill = GridBagConstraints.BOTH;
		c.weightx = 2;
		c.weighty = 1;
		c.gridx = 1;
		c.gridy = 0;
		mainPanel.add(rightPanel,c);

		c.insets = new Insets(5,5,2,3);
		c.fill = GridBagConstraints.BOTH;
		c.weightx = 0;
		c.weighty = 0;
		c.gridx = 0;
		c.gridy = 0;
		c.gridwidth = 2;
		leftPanel.add(leftPanelName, c);
		c.insets = new Insets(0,5,0,3);
		c.weightx = 1;
		c.weighty = 1;
		c.gridy = 1;
		c.gridwidth = 2;
		leftPanel.add(songPanel, c);
		c.insets = new Insets(5,5,5,3);
		c.weightx = 0;
		c.weighty = 0;
		c.gridx = 0;
		c.gridy = 2;
		c.gridwidth = 1;
		leftPanel.add(openMidiButton, c);
		c.insets = new Insets(5,5,5,3);
		c.fill = GridBagConstraints.VERTICAL;
		c.anchor = GridBagConstraints.NORTHWEST;
		c.weightx = 1;
		c.weighty = 0;
		c.gridx = 1;
		c.gridy = 2;
		c.gridwidth = 1;
		leftPanel.add(exportBtn, c);

		JPanel songButtons = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 0, 0));
		songButtons.setBackground(Color.white);
		songButtons.add(tracksBtn);
		songButtons.add(javax.swing.Box.createHorizontalStrut(10));
		songButtons.add(previewBtn);
		c.fill = GridBagConstraints.HORIZONTAL;
		c.insets = new Insets(0,5,5,3);
		c.gridx = 0;
		c.gridy = 3;
		c.gridwidth = 2;
		leftPanel.add(songButtons, c);
		tracksBtn.setVisible(false);
		previewBtn.setVisible(false);
		tracksBtn.addActionListener(e -> chooseTracks());
		previewBtn.setToolTipText("Play the chosen tracks on this computer, as the printer would (imitated sound)");
		previewBtn.addActionListener(e -> togglePreview());

		c.insets = new Insets(5,2,2,5);
		c.fill = GridBagConstraints.BOTH;
		c.weightx = 0;
		c.weighty = 0;
		c.gridx = 0;
		c.gridy = 0;
		c.gridwidth = 2;
		rightPanel.add(rightPanelName, c);
		c.insets = new Insets(0,2,5,5);
		c.fill = GridBagConstraints.HORIZONTAL;
		c.anchor = GridBagConstraints.NORTH;
		c.weightx = 1;
		c.weighty = 1;
		c.gridy = 1;
		c.gridwidth = 2;
		rightPanel.add(printerPanel, c);
		
		songPanel.setMinimumSize(new Dimension(150, 130));
		songPanel.setPreferredSize(new Dimension(350, 200));
		songPanel.setMaximumSize(new Dimension(350, 200));
		leftPanel.setBackground(Color.white);
		rightPanel.setBackground(Color.white);
		this.setBackground(Color.white);
		this.setMinimumSize(new Dimension(630, 370));
		this.setPreferredSize(new Dimension(700, 400));
		this.pack();
		
		this.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
		addWindowListener(new java.awt.event.WindowAdapter() {
			@Override
			public void windowClosing(java.awt.event.WindowEvent e) {
				saveSettings();
			}
		});
		this.setFont(new Font("Segoe UI", Font.PLAIN, 12));
		leftPanel.setFont(this.getFont());
		leftPanelName.setFont(this.getFont());
		songPanel.setFont(this.getFont());
		openMidiButton.setFont(this.getFont());
		openMidiButton.addActionListener((e)->{
			ModernDialog.runLater(()->{
				ModernDialog diag = new ModernDialog();
				diag.setTitle("Open Midi File");
				diag.setExtensions(new ModernExtensionFilter("Midi files", "*.midi", "*.mid"), /*new ModernExtensionFilter("Mp3 or WAV files", "*.mp3", "*.wav"),*/ new ModernExtensionFilter("All files", "*.*"));
				File f = diag.show(this);
				if (f != null && f.exists()) {
					importMidi(f);
				}
			});
		});
		getRootPane().setTransferHandler(new MidiDropHandler());
		exportBtn.setFont(this.getFont());
		exportBtn.addActionListener((e)->{
			exportMidiDialog();
		});
		exportBtn.setVisible(false);
		rightPanel.setFont(this.getFont());
		rightPanelName.setFont(this.getFont());
		printerPanel.setFont(this.getFont());
	}
	
	/** Opens a MIDI file dropped on the window. */
	private final class MidiDropHandler extends TransferHandler {
		private static final long serialVersionUID = 1L;

		@Override
		public boolean canImport(TransferSupport support) {
			return support.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
		}

		@Override
		public boolean importData(TransferSupport support) {
			if (!canImport(support)) return false;
			try {
				List<?> files = (List<?>) support.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
				for (Object o : files) {
					File f = (File) o;
					if (isMidi(f)) {
						// open after the drop has finished, so Windows is not kept waiting
						SwingUtilities.invokeLater(() -> importMidi(f));
						return true;
					}
				}
				SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(MainWindow.this,
						"Drop a MIDI file (.mid or .midi).", "Midi23D", JOptionPane.INFORMATION_MESSAGE));
			} catch (UnsupportedFlavorException | IOException e) {
				e.printStackTrace();
			}
			return false;
		}
	}

	private static boolean isMidi(File f) {
		String name = f.getName().toLowerCase(java.util.Locale.ROOT);
		return name.endsWith(".mid") || name.endsWith(".midi");
	}

	/** Opens a file given on the command line (a MIDI file dropped on the program's icon). */
	public void openFile(File f) {
		if (f.isFile() && isMidi(f)) importMidi(f);
	}

	private synchronized void importMidi(File f) {
		try {
			String ext = FilenameUtils.getExtension(f.toString());
			Music mus = null;
			if (ext.length() > 0) {
				if (ext.equals("mid") || ext.equals("midi")) {
					System.out.println("Importing midi file...");
					mus = MidiParser.loadFrom(f.toString(), true);
					System.out.println("Imported successfully.");
				} else /*if (ext.equals("mp3"))*/ {
					System.out.println("Importing mp3 file...");
					mus = Mp3Parser.loadFrom(f.toString(), true);
					System.out.println("Imported successfully.");
				}
			}
			if (mus == null) {
				throw new java.lang.UnsupportedOperationException();
			}
			stopPreview();
			this.music = mus;
			tracksBtn.setVisible(mus instanceof PartSelectable);
			previewBtn.setVisible(true);
			Container parent = songPanel.getParent();
			parent.remove(songPanel);
			songPanel = new InputSongPanel(f, mus, printerModel.getDefaultSongSpeed(), printerModel.getDefaultToneMultiplier());
			songPanel.setMinimumSize(new Dimension(150, 130));
			songPanel.setPreferredSize(new Dimension(350, 200));
			songPanel.setMaximumSize(new Dimension(350, 200));
			songPanel.setFont(this.getFont());
			GridBagConstraints c = new GridBagConstraints();
			c.fill = GridBagConstraints.BOTH;
			c.insets = new Insets(0,5,0,3);
			c.weightx = 1;
			c.weighty = 1;
			c.gridy = 1;
			c.gridwidth = 2;
			parent.add(songPanel,c);
			exportBtn.setVisible(true);
			this.validate();
			this.repaint();
			requestAnalysis();
		} catch (InvalidMidiDataException | IOException | UnsupportedAudioFileException | DecoderException | BitstreamException e) {
			e.printStackTrace();
			JOptionPane.showMessageDialog(this, "Cannot open " + f.getName() + ":\n" + e, "Midi23D", JOptionPane.ERROR_MESSAGE);
		}
	}

	private void chooseTracks() {
		if (!(music instanceof PartSelectable)) return;
		stopPreview();
		final PartSelectable song = (PartSelectable) music;
		Set<String> selected = song.getSelectedParts();
		JPanel list = new JPanel(new GridLayout(0, 1));
		Map<String, JCheckBox> boxes = new LinkedHashMap<>();
		for (PartSelectable.Part part : song.getParts()) {
			JCheckBox box = new JCheckBox(part.label, selected.contains(part.id));
			boxes.put(part.id, box);
			list.add(box);
		}
		JScrollPane scroll = new JScrollPane(list);
		scroll.setPreferredSize(new Dimension(480, Math.min(320, 28 * boxes.size() + 10)));
		Object[] content = {"Tick the tracks to play. The P1S has 2 motors: when more notes sound at once, the higher ones win.", scroll};
		if (JOptionPane.showConfirmDialog(this, content, "Tracks", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
		Set<String> chosen = new LinkedHashSet<>();
		boxes.forEach((id, box) -> {
			if (box.isSelected()) chosen.add(id);
		});
		if (chosen.isEmpty()) {
			JOptionPane.showMessageDialog(this, "Tick at least one track.", "Tracks", JOptionPane.WARNING_MESSAGE);
			return;
		}
		worker.submit(() -> song.selectParts(chosen));
		requestAnalysis();
	}

	private void togglePreview() {
		if (!previewBtn.getText().equals("Play test")) {
			stopPreview();
			return;
		}
		if (!(printerModel instanceof ModelBambuP1S)) {
			JOptionPane.showMessageDialog(this, "The play test works with the Bambu Lab P1S model.", "Play test", JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		final PrinterBambuP1S printer;
		try {
			printer = (PrinterBambuP1S) printerModel.createPrinterObject(printerModelArea);
		} catch (IllegalArgumentException ex) {
			JOptionPane.showMessageDialog(this, ex.getMessage(), "Invalid P1S settings", JOptionPane.ERROR_MESSAGE);
			return;
		}
		final Music mus = music;
		final int generation = ++previewGeneration;
		previewBtn.setText("Stop test");
		worker.submit(() -> {
			if (generation != previewGeneration) return;
			File temp = null;
			try {
				temp = File.createTempFile("midi23d-preview", ".gcode");
				Midi23D midi23D = new Midi23D(printer, mus, new GCodeOutput(temp), false);
				midi23D.verbose = false;
				midi23D.run();
				if (midi23D.getError() != null) throw midi23D.getError();
				byte[] audio = PrinterPreview.render(temp);
				SwingUtilities.invokeLater(() -> playPreview(audio, generation));
			} catch (Exception ex) {
				ex.printStackTrace();
				SwingUtilities.invokeLater(() -> previewFailed(ex));
			} finally {
				if (temp != null) temp.delete();
			}
		});
	}

	private void playPreview(byte[] audio, int generation) {
		if (generation != previewGeneration) return; // stopped meanwhile
		try {
			previewClip = AudioSystem.getClip();
			previewClip.open(new AudioFormat(PrinterPreview.SAMPLE_RATE, 16, 1, true, false), audio, 0, audio.length);
			previewClip.addLineListener(event -> {
				if (event.getType() == LineEvent.Type.STOP) {
					SwingUtilities.invokeLater(() -> {
						if (generation == previewGeneration) stopPreview();
					});
				}
			});
			previewClip.start();
		} catch (Exception ex) {
			ex.printStackTrace();
			previewFailed(ex);
		}
	}

	private void previewFailed(Exception ex) {
		stopPreview();
		JOptionPane.showMessageDialog(this, "Cannot play the test:\n" + ex, "Play test", JOptionPane.ERROR_MESSAGE);
	}

	private void stopPreview() {
		previewGeneration++;
		if (previewClip != null) {
			previewClip.close();
			previewClip = null;
		}
		previewBtn.setText("Play test");
	}

	/** Called by the printer panel when the selected model changes. */
	void onPrinterModelChanged(PrinterModel previous, PrinterModel current) {
		if (previous != null && previous != current
				&& (previous.getDefaultSongSpeed() != current.getDefaultSongSpeed()
				|| previous.getDefaultToneMultiplier() != current.getDefaultToneMultiplier())) {
			applySongDefaults(current);
		}
		SwingUtilities.invokeLater(this::fitToContent);
		requestAnalysis();
	}

	/** Puts the song speed and tone multiplier proposed by the printer model. */
	void applySongDefaults(PrinterModel model) {
		if (songPanel instanceof InputSongPanel) {
			((InputSongPanel) songPanel).setSongSpeed(model.getDefaultSongSpeed());
			((InputSongPanel) songPanel).setToneMultiplier(model.getDefaultToneMultiplier());
		}
	}

	private void fitToContent() {
		if (mainPanel == null) return;
		Dimension pref = mainPanel.getPreferredSize();
		Insets in = getInsets();
		int w = getWidth(); // grow only in height, the original layout width is kept
		int h = Math.max(getHeight(), pref.height + in.top + in.bottom);
		if (w != getWidth() || h != getHeight()) {
			setSize(w, h);
		}
		validate();
	}

	/** Asks for a new estimate of the playback duration / boundary validation (P1S only). */
	public void requestAnalysis() {
		if (p1sPanel == null || !(printerModel instanceof ModelBambuP1S)) return;
		if (music == null) {
			p1sPanel.showMessage("Open a song to estimate the playback duration");
			return;
		}
		p1sPanel.showMessage("Estimating playback duration...");
		analysisTimer.restart();
	}

	/** Remembers the printer model and the P1S settings for the next start. */
	private void saveSettings() {
		if (printerModel == null) return;
		try {
			P1SSettingsStore.saveLastModel(printerModel.toString());
			if (printerModel instanceof ModelBambuP1S) {
				ModelBambuP1S model = (ModelBambuP1S) printerModel;
				if (songPanel instanceof InputSongPanel) {
					model.songSpeed = ((InputSongPanel) songPanel).getSongSpeed();
					model.toneMultiplier = ((InputSongPanel) songPanel).getToneMultiplier();
				}
				P1SSettingsStore.save(model, model.calibrationStatus);
			}
		} catch (IOException e) {
			e.printStackTrace();
		}
	}

	private void runAnalysis() {
		saveSettings();
		if (!(printerModel instanceof ModelBambuP1S) || music == null) return;
		final ModelBambuP1S model = (ModelBambuP1S) printerModel;
		final int generation = ++analysisGeneration;
		final PrinterBambuP1S printer;
		try {
			printer = model.createPrinterObject(printerModelArea);
		} catch (IllegalArgumentException ex) {
			p1sPanel.showError(ex.getMessage());
			return;
		}
		final Music mus = music;
		worker.submit(() -> {
			Midi23D midi23D = new Midi23D(printer, mus, GCodeOutput.nullOutput(), false);
			midi23D.verbose = false;
			try {
				midi23D.run();
			} catch (Exception ex) {
				ex.printStackTrace();
			}
			SwingUtilities.invokeLater(() -> {
				if (generation != analysisGeneration) return; // outdated
				if (midi23D.getError() != null) {
					p1sPanel.showError("Analysis failed: " + midi23D.getError());
				} else {
					p1sPanel.showAnalysis(midi23D.getTotalDuration(), printer.getReport());
				}
			});
		});
	}

	/** Adds the .gcode extension when the user typed a name without extension. */
	private static File withGcodeExtension(File f) {
		return f.getName().contains(".") ? f : new File(f.getParentFile(), f.getName() + ".gcode");
	}

	/** @param loudnessTest true for the loudness A/B test, false for the steps/mm calibration */
	synchronized void exportCalibrationDialog(final boolean loudnessTest) {
		if (!(printerModel instanceof ModelBambuP1S)) return;
		final ModelBambuP1S model = (ModelBambuP1S) printerModel;
		ModernDialog.runLater(()->{
			ModernDialog diag = new ModernDialog();
			diag.setTitle(loudnessTest ? "Save P1S loudness test G-CODE" : "Save P1S calibration G-CODE");
			diag.setExtensions(new ModernExtensionFilter("G-CODE files", "*.gcode", "*.gco"), new ModernExtensionFilter("All files", "*.*"));
			File f = diag.showSaveDialog(this);
			if (f == null) return;
			final File out = withGcodeExtension(f);
			final PrinterBambuP1S printer;
			try {
				printer = model.createPrinterObject(printerModelArea);
			} catch (IllegalArgumentException ex) {
				JOptionPane.showMessageDialog(this, ex.getMessage(), "Invalid P1S settings", JOptionPane.ERROR_MESSAGE);
				return;
			}
			worker.submit(() -> {
				try {
					if (loudnessTest) {
						P1SCalibration.writeLoudnessTest(printer.getMotor(0).getStepsPerMillimeter(),
								printer.getMotor(1).getStepsPerMillimeter(), printer.getConfig(), new GCodeOutput(out));
					} else {
						P1SCalibration.write(printer, new GCodeOutput(out));
					}
					P1SGCodeValidator.Result r = P1SGCodeValidator.validate(out, printer.getConfig(),
							printer.getMotor(0).getStepsPerMillimeter(), printer.getMotor(1).getStepsPerMillimeter());
					SwingUtilities.invokeLater(() -> showValidation(out, r, 0, loudnessTest
							? "Listen to the 4 versions (3 s pause between them):\n1 = as is, 2 = motor current reset, 3 = + noise reduction off, 4 = + one octave higher"
							: "Play it and measure each 440 Hz reference with a tuner:\nnew steps/mm = current steps/mm × measured Hz / 440"));
				} catch (Exception ex) {
					ex.printStackTrace();
					SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this, ex.toString(), "Export failed", JOptionPane.ERROR_MESSAGE));
				}
			});
		});
	}

	private void showValidation(File out, P1SGCodeValidator.Result r, double total, String extra) {
		StringBuilder sb = new StringBuilder();
		sb.append("Saved ").append(out.getAbsolutePath()).append("\n\n");
		if (total > 0) {
			sb.append("Estimated playback: ").append(PrinterBambuP1S.formatDuration(total)).append(" (+ homing)\n");
		}
		sb.append(r.summary()).append("\n");
		appendList(sb, "Errors", r.errors);
		appendList(sb, "Warnings", r.warnings);
		if (extra != null) sb.append("\n").append(extra).append("\n");
		sb.append("\nThe file was NOT sent to the printer. Clear the bed and review it before printing.");
		JOptionPane.showMessageDialog(this, sb.toString(), r.isOk() ? "G-code exported" : "G-code exported with errors",
				r.isOk() ? JOptionPane.INFORMATION_MESSAGE : JOptionPane.WARNING_MESSAGE);
	}

	private static void appendList(StringBuilder sb, String title, List<String> items) {
		if (items.isEmpty()) return;
		sb.append("\n").append(title).append(":\n");
		for (int i = 0; i < items.size() && i < 12; i++) sb.append(" - ").append(items.get(i)).append("\n");
		if (items.size() > 12) sb.append(" ... ").append(items.size() - 12).append(" more\n");
	}
	
	private synchronized void exportMidiDialog() {
		ModernDialog.runLater(()->{
			ModernDialog diag = new ModernDialog();
			diag.setTitle("Save G-CODE File");
			diag.setExtensions(new ModernExtensionFilter("G-CODE files", "*.gco", "*.gcode"), new ModernExtensionFilter("All files", "*.*"));
			File f = diag.showSaveDialog(this);
			if (f != null) {
				exportMidi(withGcodeExtension(f));
			}
		});
	}
	
	private synchronized void exportMidi(File output) {
		saveSettings();
		final Printer p;
		try {
			p = printerModel.createPrinterObject(printerModelArea);
		} catch (IllegalArgumentException ex) {
			JOptionPane.showMessageDialog(this, ex.getMessage(), "Invalid printer settings", JOptionPane.ERROR_MESSAGE);
			return;
		}
		final Music mus = music;
		exportBtn.setEnabled(false);
		worker.submit(() -> {
			Midi23D midi23D = new Midi23D(p, mus, new GCodeOutput(output), false);
			P1SGCodeValidator.Result validation = null;
			Exception failure = null;
			try {
				midi23D.run();
				failure = midi23D.getError();
				if (failure == null && p instanceof PrinterBambuP1S) {
					PrinterBambuP1S bambu = (PrinterBambuP1S) p;
					validation = P1SGCodeValidator.validate(output, bambu.getConfig(),
							bambu.getMotor(0).getStepsPerMillimeter(), bambu.getMotor(1).getStepsPerMillimeter());
				}
			} catch (Exception e) {
				e.printStackTrace();
				failure = e;
			}
			final P1SGCodeValidator.Result fv = validation;
			final Exception ff = failure;
			SwingUtilities.invokeLater(() -> {
				exportBtn.setEnabled(true);
				if (ff != null) {
					JOptionPane.showMessageDialog(this, "Export failed:\n" + ff, "Midi23D", JOptionPane.ERROR_MESSAGE);
				} else if (fv != null) {
					p1sPanel.showAnalysis(midi23D.getTotalDuration(), ((PrinterBambuP1S) p).getReport());
					showValidation(output, fv, midi23D.getTotalDuration(), null);
				}
			});
		});
	}

	public synchronized void execute() {
		this.setLocationRelativeTo(null);
		this.setVisible(true);
	}
	
	/*
		Map<?, ?> desktopHints = (Map<?, ?>) Toolkit.getDefaultToolkit().getDesktopProperty("awt.font.desktophints");
		
		Graphics2D g2d = (Graphics2D) g;
		if (desktopHints != null) {
		    g2d.setRenderingHints(desktopHints);
		}

        *
        *
        *

        RenderingHints rh = new RenderingHints(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        rh.put(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        rh.put(RenderingHints.KEY_ALPHA_INTERPOLATION, RenderingHints.VALUE_ALPHA_INTERPOLATION_QUALITY);
        rh.put(RenderingHints.KEY_COLOR_RENDERING, RenderingHints.VALUE_COLOR_RENDER_QUALITY);
        rh.put(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        rh.put(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        
	 */

}