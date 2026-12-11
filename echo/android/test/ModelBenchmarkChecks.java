package org.aevora.pocket;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.WindowManager;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/** Runs the shipped benchmark against recognised weights already on the handset. */
public final class ModelBenchmarkChecks extends Instrumentation {
    private static final String TAG = "EchoModelBenchmark";
    private String only;
    private int repeats;

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        only = arguments.getString("benchmark_model");
        repeats = Math.max(1, Math.min(12, Integer.parseInt(arguments.getString("benchmark_repeats", "1"))));
        start();
    }

    @Override public void onStart() {
        Context context = getTargetContext();
        Bundle report = new Bundle();
        PowerManager power = context.getSystemService(PowerManager.class);
        ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
        Activity active = null;
        int status = Activity.RESULT_CANCELED;
        try {
            List<ChatModel> installed = new ArrayList<>();
            for (ChatModel model : ChatModel.values()) {
                if ((only == null || model.name().equals(only)) && new File(context.getFilesDir(), model.file).isFile())
                    installed.add(model);
            }
            if (installed.isEmpty()) throw new IOException("No matching installed benchmark models.");
            installed.sort(Comparator.comparingLong(model -> new File(context.getFilesDir(), model.file).length()));
            File nativeDir = new File(context.getApplicationInfo().nativeLibraryDir);
            active = startActivitySync(new Intent(context, Chat.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Activity display = active;
            runOnMainSync(() -> display.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON));
            report.putInt("batteryStartDeciC", batteryTemperature(context));
            report.putInt("modelsInstalled", installed.size());
            if (repeats > 1 && installed.size() != 1) throw new IOException("Select one model for repeated benchmarking.");
            int requested = installed.size() * repeats;
            report.putInt("runsRequested", requested);
            long started = SystemClock.elapsedRealtime();
            int completed = 0;
            for (int run = 0; run < requested; run++) {
                ChatModel model = installed.get(run % installed.size());
                String key = repeats == 1 ? model.name() : model.name() + "_" + (run + 1);
                if (!waitUntilCool(power)) {
                    report.putString(key, "SKIPPED | thermal status remained severe");
                    continue;
                }
                android.util.Log.i(TAG, "Starting " + model.label);
                ModelBenchmark job = new ModelBenchmark();
                ScheduledFuture<?> deadline = timer.schedule(job::stop, 90, TimeUnit.SECONDS);
                try {
                    File weights = new File(context.getFilesDir(), model.file);
                    ModelBenchmark.Result result = job.run(nativeDir, weights, context.getCacheDir(), model,
                        () -> cool(power));
                    String row = String.format(Locale.ROOT, "%s | %d | %.2f | %d | %d | %d",
                        model.label, weights.length(), result.rate, result.firstMillis, result.totalMillis,
                        power.getCurrentThermalStatus());
                    report.putString(key, row);
                    if (repeats > 1) report.putInt(key + "_batteryDeciC", batteryTemperature(context));
                    android.util.Log.i(TAG, row);
                    completed++;
                } catch (IOException error) {
                    report.putString(key, model.label + " | FAILED | " + error.getMessage());
                    android.util.Log.w(TAG, model.label + " did not complete the benchmark");
                } finally { deadline.cancel(false); }
            }
            report.putInt("runsCompleted", completed);
            report.putLong("elapsedMillis", SystemClock.elapsedRealtime() - started);
            report.putInt("modelsMeasured", repeats == 1 ? completed : completed == 0 ? 0 : 1);
            report.putInt("batteryEndDeciC", batteryTemperature(context));
            if (completed == requested) status = Activity.RESULT_OK;
        } catch (Exception error) {
            report.putString("error", error.getClass().getSimpleName() + ": " + error.getMessage());
        } finally {
            timer.shutdownNow();
            if (active != null) {
                Activity display = active;
                runOnMainSync(() -> display.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON));
            }
            finish(status, report);
        }
    }

    private static boolean cool(PowerManager power) {
        return power != null && power.getCurrentThermalStatus() < PowerManager.THERMAL_STATUS_SEVERE;
    }

    private static boolean waitUntilCool(PowerManager power) {
        long end = SystemClock.elapsedRealtime() + 20_000;
        while (!cool(power) && SystemClock.elapsedRealtime() < end) SystemClock.sleep(1000);
        return cool(power);
    }

    private static int batteryTemperature(Context context) {
        Intent state = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        return state == null ? Integer.MIN_VALUE : state.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
    }
}
