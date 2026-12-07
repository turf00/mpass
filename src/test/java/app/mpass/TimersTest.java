package app.mpass;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import javax.swing.SwingUtilities;

class TimersTest {
    @Test void clipboardOnlyClearsItsOwnCopy() throws Exception {
        Clipboard clipboard = new Clipboard("test");
        ClipboardGuard guard = new ClipboardGuard(clipboard, 30);
        guard.copy("secret");
        guard.clear();
        assertEquals("", clipboard.getData(DataFlavor.stringFlavor));
        guard.copy("secret");
        clipboard.setContents(new StringSelection("user's later copy"), null);
        guard.clear();
        assertEquals("user's later copy", clipboard.getData(DataFlavor.stringFlavor));
        guard.copy("secret");
        guard.copy("username");
        guard.clear();
        assertEquals("", clipboard.getData(DataFlavor.stringFlavor));
    }

    @Test void clipboardClearsAfterConfiguredDelay() throws Exception {
        Clipboard clipboard = new Clipboard("timer-test");
        ClipboardGuard guard = new ClipboardGuard(clipboard, 1);
        SwingUtilities.invokeAndWait(() -> guard.copy("secret"));
        long deadline = System.nanoTime() + 3_000_000_000L;
        while (!"".equals(clipboard.getData(DataFlavor.stringFlavor)) && System.nanoTime() < deadline) {
            Thread.sleep(25);
        }
        assertEquals("", clipboard.getData(DataFlavor.stringFlavor));
    }

    @Test void clipboardRetriesTemporaryUnavailabilityThenClears() throws Exception {
        BusyClipboard clipboard = new BusyClipboard();
        ClipboardGuard guard = new ClipboardGuard(clipboard, 30, 1000, 5);
        guard.copy("secret");
        clipboard.failures = 2;
        guard.clear();
        guard.clear();
        assertEquals("secret", clipboard.getData(DataFlavor.stringFlavor));
        guard.clear();
        assertEquals("", clipboard.getData(DataFlavor.stringFlavor));
        assertEquals(3, clipboard.checks);
    }

    @Test void clipboardStopsAfterBoundedNumberOfRetries() throws Exception {
        BusyClipboard clipboard = new BusyClipboard();
        ClipboardGuard guard = new ClipboardGuard(clipboard, 30, 1000, 5);
        guard.copy("secret");
        clipboard.failures = 10;
        for (int attempt = 0; attempt < 8; attempt++) guard.clear();
        assertEquals(6, clipboard.checks); // initial attempt plus five retries
        assertEquals("secret", clipboard.getData(DataFlavor.stringFlavor));
    }

    private static final class BusyClipboard extends Clipboard {
        int failures;
        int checks;

        BusyClipboard() { super("busy-test"); }

        @Override public boolean isDataFlavorAvailable(DataFlavor flavor) {
            checks++;
            if (failures-- > 0) throw new IllegalStateException("Clipboard is temporarily busy");
            return super.isDataFlavorAvailable(flavor);
        }
    }

    @Test void editingPausesTimeoutAndResumeRestartsIt() {
        AtomicLong now = new AtomicLong();
        AtomicInteger locks = new AtomicInteger();
        InactivityLock timeout = new InactivityLock(10, now::get, locks::incrementAndGet);
        try {
            timeout.resume();
            now.set(9_000_000_000L);
            timeout.activity();
            now.set(18_000_000_000L);
            timeout.check();
            assertEquals(0, locks.get());
            timeout.pause();
            now.set(100_000_000_000L);
            timeout.check();
            assertEquals(0, locks.get());
            timeout.resume();
            now.set(110_000_000_000L);
            timeout.check();
            timeout.check();
            assertEquals(1, locks.get());
        } finally {
            timeout.stop();
        }
    }
}
