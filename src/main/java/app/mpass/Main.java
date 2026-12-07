package app.mpass;

import java.nio.file.Path;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

public final class Main {
    private Main() {}

    public static void main(String[] args) {
        try {
            Config config = Config.load(Path.of("config.properties"));
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
                // Keep Swing's cross-platform look and feel if the native one is unavailable.
            }
            UiSizing.scaleFonts(config.uiScale());
            SwingUtilities.invokeLater(() -> new AppFrame(config).setVisible(true));
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(null, ex.getMessage(), "Cannot start mpass", JOptionPane.ERROR_MESSAGE);
            System.exit(1);
        }
    }
}
