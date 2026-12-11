package org.aevora.pocket;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One fixed, local completion using the same packaged engine and CPU settings as chat. */
final class ModelBenchmark {
    private static final int TOKENS = 48;
    private static final String QUESTION = "Explain how a bicycle crank turns the rear wheel. Use plain English.";
    private static final Pattern NATIVE_RATE = Pattern.compile(
        "^.*common_perf_print:\\s+eval time\\s*=\\s+[0-9.]+ ms /\\s+(\\d+) runs\\s+\\([^,]+,\\s*([0-9.]+) tokens per second\\)\\s*$");

    private Process process;
    private boolean cancelled;

    static final class Result {
        final long firstMillis, totalMillis;
        final double rate;

        Result(long firstMillis, long totalMillis, double rate) {
            this.firstMillis = firstMillis;
            this.totalMillis = totalMillis;
            this.rate = rate;
        }

        String format(Locale locale) {
            String first = firstMillis < 0 ? "No visible text in this run"
                : String.format(locale, "%.1f s to first text", firstMillis / 1000d);
            return String.format(locale, "%.2f tokens/s decoding\n%s · %.1f s total", rate, first, totalMillis / 1000d);
        }
    }

    Result run(File nativeDir, File weights, File cache, ChatModel model, BooleanSupplier cool)
            throws IOException, InterruptedException {
        check(cool);
        File diagnostics = File.createTempFile("echo-benchmark-", ".txt", cache);
        try {
            ProcessBuilder builder = new ProcessBuilder(new File(nativeDir, "libanswer.so").getPath(),
                "-m", weights.getPath(), "-p", model.prompt("", QUESTION, ""), "-n", Integer.toString(TOKENS),
                "-c", "1024", "-t", "4", "-ngl", "0", "--seed", "42", "--no-conversation", "--no-display-prompt",
                "--no-warmup", "--simple-io", "--ignore-eos", "--perf");
            builder.environment().put("LD_LIBRARY_PATH", nativeDir.getPath());
            builder.redirectError(diagnostics);
            long started = System.nanoTime();
            Process running = start(builder);
            running.getOutputStream().close();
            long first = -1;
            StringBuilder visible = new StringBuilder();
            try (Reader output = new InputStreamReader(running.getInputStream(), StandardCharsets.UTF_8)) {
                char[] block = new char[128];
                for (int count; (count = output.read(block)) != -1;) {
                    check(cool);
                    if (first < 0) {
                        if (visible.length() + count > 8192) throw new IOException("The benchmark output exceeded its limit.");
                        visible.append(block, 0, count);
                        if (!LocalAnswerText.visible(visible.toString(), true).isEmpty()) first = elapsed(started);
                    }
                }
            }
            int status = running.waitFor();
            long total = elapsed(started);
            check(cool);
            if (status != 0) throw new IOException("The model did not complete this benchmark.");
            try (BufferedReader log = new BufferedReader(new InputStreamReader(new FileInputStream(diagnostics), StandardCharsets.UTF_8))) {
                return new Result(first, total, rate(log));
            }
        } finally {
            stop();
            diagnostics.delete();
        }
    }

    private synchronized Process start(ProcessBuilder builder) throws IOException {
        if (cancelled) throw new IOException("Benchmark stopped.");
        process = builder.start();
        return process;
    }

    synchronized void stop() {
        cancelled = true;
        if (process != null) { process.destroyForcibly(); process = null; }
    }

    private synchronized void check(BooleanSupplier cool) throws IOException {
        if (cancelled) throw new IOException("Benchmark stopped.");
        if (!cool.getAsBoolean()) throw new IOException("The phone is too warm for a comparable benchmark. Let it cool and try again.");
    }

    private static double rate(BufferedReader diagnostics) throws IOException {
        for (String line; (line = diagnostics.readLine()) != null;) {
            Matcher match = NATIVE_RATE.matcher(line);
            if (match.matches()) {
                int evaluations = Integer.parseInt(match.group(1));
                // The runtime can sample the first generated token from the last prompt evaluation.
                if (evaluations != TOKENS - 1 && evaluations != TOKENS) continue;
                double rate = Double.parseDouble(match.group(2));
                if (Double.isFinite(rate) && rate > 0) return rate;
            }
        }
        throw new IOException("The engine did not report a complete decoding measurement.");
    }

    private static long elapsed(long started) { return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started); }
}
