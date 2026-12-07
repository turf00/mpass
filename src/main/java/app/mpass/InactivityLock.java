package app.mpass;

import java.util.function.LongSupplier;
import javax.swing.Timer;

/** Runs on the Swing event thread. An active editor explicitly pauses the timeout. */
public final class InactivityLock {
    private final long timeoutNanos;
    private final LongSupplier clock;
    private final Runnable lock;
    private final Timer timer;
    private long lastActivity;
    private boolean paused = true;

    public InactivityLock(int seconds, Runnable lock) {
        this(seconds, System::nanoTime, lock);
    }

    InactivityLock(int seconds, LongSupplier clock, Runnable lock) {
        this.timeoutNanos = seconds * 1_000_000_000L;
        this.clock = clock;
        this.lock = lock;
        this.timer = new Timer(1000, event -> check());
        this.timer.start();
    }

    public void activity() {
        lastActivity = clock.getAsLong();
    }

    public void resume() {
        activity();
        paused = false;
    }

    public void pause() {
        paused = true;
    }

    void check() {
        if (!paused && clock.getAsLong() - lastActivity >= timeoutNanos) {
            pause();
            lock.run();
        }
    }

    public void stop() {
        timer.stop();
    }
}
