package org.warp.midito3d;

import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

import javax.sound.midi.InvalidMidiDataException;

import org.warp.midito3d.music.Music;
import org.warp.midito3d.music.midi.MidiParser;
import org.warp.midito3d.printers.GCodeOutput;
import org.warp.midito3d.printers.Motor;
import org.warp.midito3d.printers.Printer;
import org.warp.midito3d.printers.Printer2Axes;
import org.warp.midito3d.printers.Printer3Axes;
import org.warp.midito3d.printers.Printer4Axes;
import org.warp.midito3d.printers.P1SCalibration;
import org.warp.midito3d.printers.P1SGCodeValidator;
import org.warp.midito3d.printers.PrinterBambuP1S;
import org.warp.midito3d.printers.PrinterZAxis;

public class CommandLineManager {
	public static void execute(String[] args) {
		Scanner scanner = null;
		try {
			GCodeOutput output = new GCodeOutput(args[1]);
			boolean motorTest = (args.length >= 5)?Boolean.parseBoolean(args[5-1]):false;
			List<Integer> blacklistedChannels = new ArrayList<Integer>();
			if (args.length >= 6) {
				final String[] blacklistedChannelsStr = args[6-1].split("\\s*,\\s*");
				for (int i = 0; i < blacklistedChannelsStr.length; i++)
					blacklistedChannels.add(Integer.parseInt(blacklistedChannelsStr[i]));
			}

			float speedMultiplier = Float.parseFloat(args[2]);
			float toneMultiplier = Float.parseFloat(args[3]);
			
			scanner = new Scanner(System.in);
			System.out.println("Choose the number of axes to use:\n1:\tOnly axis Z\n3:\tX,Y,Z axes\n4:\tX,Y,Z axes and extruder (WARNING: The extruder must be over 150 degrees to move)\n5:\tBambu Lab P1S (CoreXY, X/Y motors only, no heating)");
			int printerAxes = scanner.nextInt();
			
			if ((printerAxes != 1) & (printerAxes != 2) & (printerAxes != 3) & (printerAxes != 4) & (printerAxes != 5)) {
				System.err.println("Please pick one of the possible answers!");
				System.exit(1);
			}

			Music music = MidiParser.loadFrom(args[0], true);
			
			music.setBlacklistedChannels(blacklistedChannels);
			music.setSpeedMultiplier(speedMultiplier);
			music.setToneMultiplier(toneMultiplier);
			
			Printer printer = null;
			
			String[] axisName = new String[]{"x", "y", "z", "extruder"};
			if (printerAxes == 1) {
				axisName[0] = "z";
			}
			int motorsCount = printerAxes == 5 ? 2 : printerAxes;
			if (printerAxes == 5) {
				axisName[0] = "A (CoreXY, X steps/mm, P1S initial value 80)";
				axisName[1] = "B (CoreXY, Y steps/mm, P1S initial value 80)";
			}
			Motor[] motors = new Motor[motorsCount];
			for (int m = 0; m < motorsCount; m++) {
				System.out.println("Select the speed of the "+axisName[m]+"-axis motor:\n(Usually it's 100 for the x,y,z,extruder axis and 800 for the z axis)");
				motors[m] = new Motor(scanner.nextInt());
			}

			switch (printerAxes) {
				case 1:
					printer = new PrinterZAxis(motors[0], new PrinterArea(10, 10, 10, 50, 50, 40));
					break;
				case 2:
					printer = new Printer2Axes(motors[0], motors[1], new PrinterArea(new int[]{10, 10}, new int[]{50, 50}));
					break;
				case 3:
					printer = new Printer3Axes(motors[0], motors[1], motors[2], new PrinterArea(10, 10, 10, 50, 50, 40));
					break;
				case 4:
					printer = new Printer4Axes(motors[0], motors[1], motors[2], motors[3], new PrinterArea(new int[] {10, 10, 10, 0}, new int[] {50, 50, 40, 100000000}));
					break;
				case 5:
					printer = new PrinterBambuP1S(motors[0], motors[1], new PrinterBambuP1S.Config());
					break;
			}
			
			Midi23D Midi23D = new Midi23D(printer, music, output, motorTest);
			Midi23D.run();
		} catch (InvalidMidiDataException | IOException | URISyntaxException e) {
			e.printStackTrace();
		}
		if (scanner != null) {
			scanner.close();
		}
	}

	private static void usage() {
		System.out.println("Options:");
		System.out.println("  --p1s <input.mid> <output.gcode> [speed=0.5] [tone=1] [stepsA=80] [stepsB=80] [minX maxX minY maxY]");
		System.out.println("        Bambu Lab P1S (CoreXY) G-code, validated after export. Never sent to the printer.");
		System.out.println("  --p1s-calibration <output.gcode> [stepsA=80] [stepsB=80]");
		System.out.println("  --p1s-loudness-test <output.gcode> [stepsA=80] [stepsB=80]");
		System.out.println("  --validate-p1s <file.gcode> [stepsA=80] [stepsB=80] [minX maxX minY maxY]");
	}

	private static String arg(String[] args, int i, String def) {
		return args.length > i ? args[i] : def;
	}

	private static PrinterBambuP1S.Config configFromArgs(String[] args, int first) {
		PrinterBambuP1S.Config cfg = new PrinterBambuP1S.Config();
		if (args.length >= first + 4) {
			cfg.minX = Double.parseDouble(args[first]);
			cfg.maxX = Double.parseDouble(args[first + 1]);
			cfg.minY = Double.parseDouble(args[first + 2]);
			cfg.maxY = Double.parseDouble(args[first + 3]);
		}
		return cfg;
	}

	/**
	 * Non-interactive options (see {@link #usage()}).
	 * @return process exit code
	 */
	public static int executeOption(String[] args) {
		try {
			switch (args[0]) {
				case "--p1s": {
					if (args.length < 3) { usage(); return 2; }
					Music music = MidiParser.loadFrom(args[1], false);
					music.setSpeedMultiplier(Double.parseDouble(arg(args, 3, "0.5")));
					music.setToneMultiplier(Float.parseFloat(arg(args, 4, "1")));
					double spmA = Double.parseDouble(arg(args, 5, "80"));
					double spmB = Double.parseDouble(arg(args, 6, "80"));
					PrinterBambuP1S.Config cfg = configFromArgs(args, 7);
					PrinterBambuP1S printer = new PrinterBambuP1S(new Motor(spmA), new Motor(spmB), cfg);
					File out = new File(args[2]);
					Midi23D midi23D = new Midi23D(printer, music, new GCodeOutput(out), false);
					midi23D.verbose = false;
					midi23D.run();
					if (midi23D.getError() != null) throw midi23D.getError();
					System.out.println("Song duration: " + PrinterBambuP1S.formatDuration(midi23D.getSongDuration())
							+ ", total playback: " + PrinterBambuP1S.formatDuration(midi23D.getTotalDuration()) + " (+ homing)");
					System.out.println("Generator: " + printer.getReport().summary());
					for (String w : printer.getReport().warnings) System.out.println("  warning: " + w);
					for (String e : printer.getReport().errors) System.out.println("  error: " + e);
					return printValidation(P1SGCodeValidator.validate(out, cfg, spmA, spmB));
				}
				case "--p1s-calibration": {
					if (args.length < 2) { usage(); return 2; }
					double spmA = Double.parseDouble(arg(args, 2, "80"));
					double spmB = Double.parseDouble(arg(args, 3, "80"));
					PrinterBambuP1S.Config cfg = new PrinterBambuP1S.Config();
					File out = new File(args[1]);
					P1SCalibration.write(new PrinterBambuP1S(new Motor(spmA), new Motor(spmB), cfg), new GCodeOutput(out));
					return printValidation(P1SGCodeValidator.validate(out, cfg, spmA, spmB));
				}
				case "--p1s-loudness-test": {
					if (args.length < 2) { usage(); return 2; }
					double spmA = Double.parseDouble(arg(args, 2, "80"));
					double spmB = Double.parseDouble(arg(args, 3, "80"));
					PrinterBambuP1S.Config cfg = new PrinterBambuP1S.Config();
					File out = new File(args[1]);
					P1SCalibration.writeLoudnessTest(spmA, spmB, cfg, new GCodeOutput(out));
					return printValidation(P1SGCodeValidator.validate(out, cfg, spmA, spmB));
				}
				case "--validate-p1s": {
					if (args.length < 2) { usage(); return 2; }
					double spmA = Double.parseDouble(arg(args, 2, "80"));
					double spmB = Double.parseDouble(arg(args, 3, "80"));
					return printValidation(P1SGCodeValidator.validate(new File(args[1]), configFromArgs(args, 4), spmA, spmB));
				}
				default:
					usage();
					return 2;
			}
		} catch (Exception e) {
			e.printStackTrace();
			return 1;
		}
	}

	private static int printValidation(P1SGCodeValidator.Result r) {
		System.out.println("Validation: " + r.summary());
		for (String e : r.errors) System.out.println("  error: " + e);
		for (String w : r.warnings) System.out.println("  warning: " + w);
		return r.isOk() ? 0 : 1;
	}
}
