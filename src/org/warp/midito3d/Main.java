package org.warp.midito3d;

import com.formdev.flatlaf.FlatLightLaf;
import com.formdev.flatlaf.util.UIScale;
import javax.swing.UIManager;
import org.warp.midito3d.gui.MainWindow;

public class Main {
	
	public static void main(String[] args) {
		if (args.length > 0 && args[0].startsWith("--")) {
			System.exit(CommandLineManager.executeOption(args));
			return;
		}
		if (args.length <= 2) {
			try {
				FlatLightLaf.setup();
		    } catch (Exception e) {
		    	e.printStackTrace();
		       // handle exception
		    }
			MainWindow window = new MainWindow();
			window.execute();
			if (args.length == 1) {
				javax.swing.SwingUtilities.invokeLater(() -> window.openFile(new java.io.File(args[0])));
			}
		} else {
			CommandLineManager.execute(args);
		}
	}
}
