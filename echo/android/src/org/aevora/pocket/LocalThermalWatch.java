package org.aevora.pocket;

import android.os.PowerManager;
import java.io.IOException;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

/** Stops only the native process associated with this inference. */
final class LocalThermalWatch implements PowerManager.OnThermalStatusChangedListener, AutoCloseable {
    private final PowerManager power;
    private final Runnable stopProcess;
    private final AtomicBoolean overheating = new AtomicBoolean();
    private volatile boolean active;

    LocalThermalWatch(PowerManager power, Runnable stopProcess) {
        this.power = power;
        this.stopProcess = stopProcess;
    }

    void start(Executor executor) {
        active = true;
        if (power != null) power.addThermalStatusListener(executor, this);
    }

    @Override public void onThermalStatusChanged(int status) {
        if (active && status >= PowerManager.THERMAL_STATUS_SEVERE && overheating.compareAndSet(false, true)) stopProcess.run();
    }

    void check() throws IOException {
        if (overheating.get())
            throw new IOException("ECHO stopped the local model because the phone got too hot. Let it cool, then try again.");
    }

    @Override public void close() {
        active = false;
        if (power != null) power.removeThermalStatusListener(this);
    }
}
