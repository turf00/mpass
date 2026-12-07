package app.mpass;

import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import javax.swing.Timer;

/** Only clears clipboard contents that still match the last password copied by this app. */
public final class ClipboardGuard {
    private final Clipboard clipboard;
    private final int delayMillis;
    private Timer timer;
    private String copied;

    public ClipboardGuard(int seconds) {
        this(Toolkit.getDefaultToolkit().getSystemClipboard(), seconds);
    }

    ClipboardGuard(Clipboard clipboard, int seconds) {
        this.clipboard = clipboard;
        this.delayMillis = Math.multiplyExact(seconds, 1000);
    }

    public void copy(String password) {
        clipboard.setContents(new StringSelection(password), null);
        if (timer != null) timer.stop();
        copied = password;
        timer = new Timer(delayMillis, event -> clear());
        timer.setRepeats(false);
        timer.start();
    }

    public void clear() {
        if (timer != null) timer.stop();
        if (copied == null) return;
        try {
            if (clipboard.isDataFlavorAvailable(DataFlavor.stringFlavor)
                    && copied.equals(clipboard.getData(DataFlavor.stringFlavor))) {
                clipboard.setContents(new StringSelection(""), null);
            }
        } catch (Exception ignored) {
            // A clipboard owned by another application can be temporarily unavailable.
        } finally {
            copied = null;
        }
    }
}
