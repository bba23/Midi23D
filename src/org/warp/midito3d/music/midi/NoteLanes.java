package org.warp.midito3d.music.midi;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

import javax.sound.midi.MidiEvent;
import javax.sound.midi.Sequence;
import javax.sound.midi.ShortMessage;
import javax.sound.midi.Track;

/**
 * Distributes the notes of a MIDI song over the motors. Overlapping notes are all taken into account:
 * the highest ones sound, a note stays on its motor while it lasts, and a note repeated on the same
 * pitch is separated from the previous one by a short silence.
 */
final class NoteLanes {

	private static final double REPEAT_GAP_SECONDS = 0.02;

	private static final class Tone {
		final int pitch;
		final long start;
		long end = -1;

		Tone(int pitch, long start) {
			this.pitch = pitch;
			this.start = start;
		}
	}

	private NoteLanes() {
	}

	static List<DoubleSequence> build(Sequence sequence, int motors) {
		List<Tone> tones = read(sequence);
		TreeMap<Long, List<Tone>> starts = new TreeMap<>(), ends = new TreeMap<>();
		for (Tone t : tones) {
			starts.computeIfAbsent(t.start, k -> new ArrayList<>()).add(t);
			ends.computeIfAbsent(t.end, k -> new ArrayList<>()).add(t);
		}
		TreeMap<Long, Boolean> boundaries = new TreeMap<>();
		starts.keySet().forEach(k -> boundaries.put(k, true));
		ends.keySet().forEach(k -> boundaries.put(k, true));

		// a song that never has two notes at once is played by all motors together (louder)
		boolean single = true;
		int sounding = 0;
		for (long tick : boundaries.keySet()) {
			if (ends.containsKey(tick)) sounding -= ends.get(tick).size();
			if (starts.containsKey(tick)) sounding += starts.get(tick).size();
			if (sounding > 1) single = false;
		}

		double secondsPerTick = sequence.getMicrosecondLength() / 1000000d / Math.max(1, sequence.getTickLength());
		long gap = Math.max(1, Math.round(REPEAT_GAP_SECONDS / secondsPerTick));

		List<DoubleSequence> lanes = new ArrayList<>();
		for (int i = 0; i < motors; i++) lanes.add(new DoubleSequence());
		List<Tone> active = new ArrayList<>();
		Tone[] playing = new Tone[motors];
		long[] since = new long[motors];

		for (long tick : boundaries.keySet()) {
			if (ends.containsKey(tick)) active.removeAll(ends.get(tick));
			if (starts.containsKey(tick)) active.addAll(starts.get(tick));

			// the highest different pitches, newest note first when two are equal
			List<Tone> sorted = new ArrayList<>(active);
			sorted.sort((a, b) -> a.pitch != b.pitch ? Integer.compare(b.pitch, a.pitch) : Long.compare(b.start, a.start));
			List<Tone> chosen = new ArrayList<>();
			for (Tone t : sorted) {
				if (chosen.size() < motors && (chosen.isEmpty() || chosen.get(chosen.size() - 1).pitch != t.pitch)) chosen.add(t);
			}

			Tone[] next = new Tone[motors];
			// first keep every pitch on the motor that already plays it
			for (int i = 0; i < motors; i++) {
				if (playing[i] == null) continue;
				for (Tone t : chosen) {
					if (t.pitch == playing[i].pitch) {
						next[i] = t;
						chosen.remove(t);
						break;
					}
				}
			}
			for (int i = 0; i < motors; i++) {
				if (next[i] == null && !chosen.isEmpty()) next[i] = chosen.remove(0);
			}
			if (single) {
				for (int i = 1; i < motors; i++) next[i] = next[0];
			}

			for (int i = 0; i < motors; i++) {
				Tone old = playing[i], now = next[i];
				if (now != null && old != null && now != old && now.pitch == old.pitch && now.start == tick) {
					// struck again: a short silence, never more than half of the previous note
					long silence = Math.min(gap, (tick - since[i]) / 2);
					if (silence > 0) lanes.get(i).putEvent(tick - silence, 0);
				}
				lanes.get(i).putEvent(tick, now == null ? 0 : hertz(now.pitch));
				if (now != old) since[i] = tick;
				playing[i] = now;
			}
		}
		return lanes;
	}

	private static List<Tone> read(Sequence sequence) {
		List<Tone> tones = new ArrayList<>();
		for (Track track : sequence.getTracks()) {
			Tone[][] open = new Tone[16][128];
			int[] program = new int[16];
			for (int i = 0; i < track.size(); i++) {
				MidiEvent event = track.get(i);
				if (!(event.getMessage() instanceof ShortMessage)) continue;
				ShortMessage m = (ShortMessage) event.getMessage();
				int channel = m.getChannel(), command = m.getCommand();
				if (command == ShortMessage.PROGRAM_CHANGE) program[channel] = m.getData1();
				if (command != ShortMessage.NOTE_ON && command != ShortMessage.NOTE_OFF) continue;
				int pitch = m.getData1();
				Tone current = open[channel][pitch];
				if (current != null) {
					current.end = event.getTick();
					if (current.end > current.start) tones.add(current);
					open[channel][pitch] = null;
				}
				// percussive sound effects (instruments 112-119) are not music
				boolean ignored = program[channel] >= 112 && program[channel] < 120;
				if (command == ShortMessage.NOTE_ON && m.getData2() > 0 && !ignored) {
					open[channel][pitch] = new Tone(pitch, event.getTick());
				}
			}
		}
		return tones;
	}

	private static double hertz(int pitch) {
		return 440d * Math.pow(2, (pitch - 69) / 12d);
	}
}
