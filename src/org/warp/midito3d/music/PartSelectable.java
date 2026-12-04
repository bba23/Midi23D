package org.warp.midito3d.music;

import java.util.List;
import java.util.Set;

/** A song made of separate parts (MIDI track + channel) that can be switched on and off. */
public interface PartSelectable {

	final class Part {
		public final String id;
		public final String label;
		public final boolean drums;

		public Part(String id, String label, boolean drums) {
			this.id = id;
			this.label = label;
			this.drums = drums;
		}
	}

	List<Part> getParts();

	Set<String> getSelectedParts();

	/** @param ids the parts to play; call it on the thread that generates the G-code */
	void selectParts(Set<String> ids);
}
