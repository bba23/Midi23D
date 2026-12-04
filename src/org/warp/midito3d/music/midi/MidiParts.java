package org.warp.midito3d.music.midi;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;

import javax.sound.midi.InvalidMidiDataException;
import javax.sound.midi.MetaMessage;
import javax.sound.midi.MidiEvent;
import javax.sound.midi.MidiMessage;
import javax.sound.midi.Sequence;
import javax.sound.midi.ShortMessage;
import javax.sound.midi.Track;

import org.warp.midito3d.music.PartSelectable.Part;

/** Finds the parts of a MIDI file and builds a copy that holds only some of them. */
final class MidiParts {

	private static final String[] FAMILIES = {"Piano", "Chromatic percussion", "Organ", "Guitar", "Bass", "Strings",
			"Ensemble", "Brass", "Reed", "Pipe", "Synth lead", "Synth pad", "Synth effects", "Ethnic", "Percussive", "Sound effects"};

	private MidiParts() {
	}

	private static boolean isNote(MidiMessage m) {
		if (!(m instanceof ShortMessage)) return false;
		int command = ((ShortMessage) m).getCommand();
		return command == ShortMessage.NOTE_ON || command == ShortMessage.NOTE_OFF;
	}

	static List<Part> list(Sequence sequence) {
		List<Part> parts = new ArrayList<>();
		Track[] tracks = sequence.getTracks();
		for (int t = 0; t < tracks.length; t++) {
			String name = "";
			TreeMap<Integer, Integer> notes = new TreeMap<>(); // channel -> note count
			int[] program = new int[16];
			for (int i = 0; i < tracks[t].size(); i++) {
				MidiMessage m = tracks[t].get(i).getMessage();
				if (m instanceof MetaMessage && ((MetaMessage) m).getType() == 0x03) {
					name = new String(((MetaMessage) m).getData(), StandardCharsets.UTF_8).trim();
				} else if (m instanceof ShortMessage) {
					ShortMessage s = (ShortMessage) m;
					if (s.getCommand() == ShortMessage.PROGRAM_CHANGE) program[s.getChannel()] = s.getData1();
					if (s.getCommand() == ShortMessage.NOTE_ON && s.getData2() > 0) notes.merge(s.getChannel(), 1, Integer::sum);
				}
			}
			for (int channel : notes.keySet()) {
				boolean drums = channel == 9;
				String label = "Track " + (t + 1) + (name.isEmpty() ? "" : " \"" + name + "\"") + " - channel " + (channel + 1)
						+ ", " + (drums ? "Drums" : FAMILIES[program[channel] / 8]) + " (" + notes.get(channel) + " notes)";
				parts.add(new Part(t + ":" + channel, label, drums));
			}
		}
		return parts;
	}

	/** Copy of the song without the notes of the other parts. Tempo, instruments and length are kept. */
	static Sequence filter(Sequence source, Set<String> selected) {
		try {
			Sequence copy = new Sequence(source.getDivisionType(), source.getResolution());
			Track[] tracks = source.getTracks();
			Track first = null;
			for (int t = 0; t < tracks.length; t++) {
				Track out = copy.createTrack();
				if (first == null) first = out;
				for (int i = 0; i < tracks[t].size(); i++) {
					MidiEvent e = tracks[t].get(i);
					if (!isNote(e.getMessage()) || selected.contains(t + ":" + ((ShortMessage) e.getMessage()).getChannel())) {
						out.add(e);
					}
				}
			}
			// same length as the original, so that the timing does not change
			if (first != null) first.add(new MidiEvent(new MetaMessage(0x2F, new byte[0], 0), source.getTickLength()));
			return copy;
		} catch (InvalidMidiDataException e) {
			throw new IllegalStateException(e);
		}
	}
}
