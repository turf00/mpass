package app.mpass;

import java.nio.file.Path;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

public final class Main {
    private Main() {}

    public static void main(String[] args) {
        try {
            Config config = Config.load(Path.of("config.properties"));
            SwingUtilities.invokeLater(() -> new AppFrame(config).setVisible(true));
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(null, ex.getMessage(), "Cannot start mpass", JOptionPane.ERROR_MESSAGE);
            System.exit(1);
        }
    }
}
