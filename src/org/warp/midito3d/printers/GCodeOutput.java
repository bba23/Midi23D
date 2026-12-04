package org.warp.midito3d.printers;

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;

public class GCodeOutput {
	
	Path path;
	BufferedWriter bw;
	
	public GCodeOutput(String path) throws URISyntaxException {
		this.path = new File(path).toPath();
	}

	public GCodeOutput(File path) {
		this.path = path.toPath();
	}

	/** For outputs that do not write to a file (see {@link #nullOutput()}). */
	protected GCodeOutput() {
		this.path = null;
	}

	/** @return an output that discards everything, used to analyze a song without writing a file */
	public static GCodeOutput nullOutput() {
		return new GCodeOutput() {
			@Override
			public void openAndLock() {
			}

			@Override
			public void write(String string) {
			}

			@Override
			public void close() {
			}
		};
	}

	public void openAndLock() throws IOException {
		Files.deleteIfExists(path);
		Files.createFile(path);
		bw = Files.newBufferedWriter(path);
		bw.flush();
	}

	public void write(String string) throws IOException {
		bw.write(string);
	}

	public void writeLine(String string) throws IOException {
		write(string+"\n");
	}

	public void close() throws IOException {
		bw.flush();
		bw.close();
		bw = null;
	}

}
