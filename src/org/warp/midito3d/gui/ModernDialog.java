package org.warp.midito3d.gui;

import java.io.File;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;

import com.formdev.flatlaf.util.SystemFileChooser;

/**
 * Open / save dialog: the operating system's own one (Windows Explorer on Windows).
 * @author Andrea Cavalli
 */
public class ModernDialog {

	private final SystemFileChooser chooser = new SystemFileChooser();

	public static void runLater(Runnable r) {
		SwingUtilities.invokeLater(r);
	}

	/** File name proposed in the save dialog. */
	public void setDefaultFileName(String name) {
		chooser.setSelectedFile(new File(name));
	}

	public void setTitle(String text) {
		chooser.setDialogTitle(text);
	}

	public void setExtensions(ModernExtensionFilter... filters) {
		chooser.resetChoosableFileFilters();
		chooser.setAcceptAllFileFilterUsed(false);
		boolean all = false;
		for (ModernExtensionFilter filter : filters) {
			if (filter.filters[0].equals("*.*")) {
				all = true;
				continue;
			}
			String[] extensions = new String[filter.filters.length];
			for (int i = 0; i < extensions.length; i++) extensions[i] = filter.filters[i].substring(2);
			chooser.addChoosableFileFilter(new SystemFileChooser.FileNameExtensionFilter(filter.name, extensions));
		}
		if (all) chooser.setAcceptAllFileFilterUsed(true);
	}

	public File show(JFrame parent) {
		return chooser.showOpenDialog(parent) == SystemFileChooser.APPROVE_OPTION ? chooser.getSelectedFile() : null;
	}

	public File showSaveDialog(JFrame parent) {
		return chooser.showSaveDialog(parent) == SystemFileChooser.APPROVE_OPTION ? chooser.getSelectedFile() : null;
	}

	public static class ModernExtensionFilter {
		public String[] filters;
		public String name;

		public ModernExtensionFilter(String name, String... filters) {
			this.filters = filters;
			this.name = name;
		}
	}
}
