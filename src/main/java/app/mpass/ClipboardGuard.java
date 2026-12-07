package app.mpass;

import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.io.IOException;
import javax.swing.Timer;

/** Only clears clipboard contents that still match the last text copied by this app. */
public final class ClipboardGuard {
    private final Clipboard clipboard;
    private final int delayMillis;
    private final int retryMillis;
    private final int maxRetries;
    private Timer timer;
    private String copied;
    private int retriesRemaining;
    private long generation;

    public ClipboardGuard(int seconds) {
        this(Toolkit.getDefaultToolkit().getSystemClipboard(), seconds);
    }

    ClipboardGuard(Clipboard clipboard, int seconds) {
        this(clipboard, seconds, 1000, 5);
    }

    ClipboardGuard(Clipboard clipboard, int seconds, int retryMillis, int maxRetries) {
        this.clipboard = clipboard;
        this.delayMillis = Math.multiplyExact(seconds, 1000);
        this.retryMillis = retryMillis;
        this.maxRetries = maxRetries;
    }

    public synchronized void copy(String text) {
        clipboard.setContents(new StringSelection(text), null);
        if (timer != null) timer.stop();
        copied = text;
        retriesRemaining = maxRetries;
        schedule(delayMillis, ++generation);
    }

    private void schedule(int delay, long token) {
        timer = new Timer(delay, event -> attemptClear(token));
        timer.setRepeats(false);
        timer.start();
    }

    public synchronized void clear() {
        attemptClear(generation);
    }

    private synchronized void attemptClear(long token) {
        if (token != generation) return;
        if (timer != null) timer.stop();
        if (copied == null) return;
        try {
            if (clipboard.isDataFlavorAvailable(DataFlavor.stringFlavor)
                    && copied.equals(clipboard.getData(DataFlavor.stringFlavor))) {
                clipboard.setContents(new StringSelection(""), null);
            }
            copied = null;
        } catch (IllegalStateException | IOException ex) {
            if (retriesRemaining-- > 0) {
                schedule(retryMillis, token);
            } else {
                copied = null;
            }
        } catch (Exception ignored) {
            // Another application may have replaced the text between checking and reading it.
            copied = null;
        }
    }
}
