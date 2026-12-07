package app.mpass;

import java.awt.Dimension;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import javax.swing.UIDefaults;
import javax.swing.UIManager;
import javax.swing.plaf.FontUIResource;

final class UiSizing {
    private UiSizing() {}

    static void scaleFonts(double scale) {
        UIDefaults defaults = UIManager.getLookAndFeelDefaults();
        for (Object key : defaults.keySet()) {
            if (key instanceof String name && name.endsWith(".font") && defaults.get(key) instanceof Font font) {
                UIManager.put(key, new FontUIResource(font.deriveFont((float) (font.getSize2D() * scale))));
            }
        }
    }

    static Dimension fit(int preferredWidth, int preferredHeight, Rectangle available, double fraction) {
        return new Dimension(Math.max(1, Math.min(preferredWidth, (int) (available.width * fraction))),
                Math.max(1, Math.min(preferredHeight, (int) (available.height * fraction))));
    }

    static Rectangle availableScreen() {
        return GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
    }

    static int pixels(int value, double scale) {
        return (int) Math.round(value * scale);
    }
}
