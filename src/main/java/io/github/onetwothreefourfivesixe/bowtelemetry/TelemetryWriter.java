package io.github.onetwothreefourfivesixe.bowtelemetry;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Appends newline-delimited JSON on a background thread, so that disk IO never stalls the
 * client tick.
 * <p>
 * Samples are handed over as finished strings: no game object ever crosses the thread
 * boundary, which keeps this safe without locking the world.
 */
final class TelemetryWriter {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String POISON = "\u0000stop";
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final BlockingQueue<String> queue = new ArrayBlockingQueue<>(8192);
    private final AtomicLong dropped = new AtomicLong();
    private final AtomicLong written = new AtomicLong();
    private final Path file;
    private final Thread thread;

    private volatile boolean running = true;

    private TelemetryWriter(Path file) {
        this.file = file;
        this.thread = new Thread(this::drain, "bowtelemetry-writer");
        this.thread.setDaemon(true);
    }

    /** Opens a fresh {@code session-<timestamp>.jsonl} in {@code directory} and starts draining. */
    static TelemetryWriter start(Path directory) throws IOException {
        Files.createDirectories(directory);
        var target = directory.resolve("session-" + STAMP.format(LocalDateTime.now()) + ".jsonl");
        var writer = new TelemetryWriter(target);
        writer.thread.start();
        return writer;
    }

    Path file() {
        return file;
    }

    long written() {
        return written.get();
    }

    long dropped() {
        return dropped.get();
    }

    /**
     * Queues one JSON line. Never blocks: if the writer falls behind, the sample is counted
     * as dropped and discarded rather than stuttering the game.
     */
    void submit(String line) {
        if (!queue.offer(line))
            dropped.incrementAndGet();
    }

    /** Flushes what is queued and shuts the thread down, waiting up to three seconds. */
    void stop() {
        running = false;
        queue.offer(POISON);
        try {
            thread.join(3000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void drain() {
        try (BufferedWriter out = Files.newBufferedWriter(file, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
            while (true) {
                String line = queue.poll(200L, TimeUnit.MILLISECONDS);

                if (line == null) {
                    // Idle: flush what we have so a crash loses as little as possible.
                    out.flush();
                    if (!running)
                        break;
                    continue;
                }

                if (POISON.equals(line)) {
                    // Write out anything queued behind the pill, then finish.
                    while ((line = queue.poll()) != null) {
                        if (POISON.equals(line))
                            continue;
                        writeLine(out, line);
                    }
                    break;
                }

                writeLine(out, line);
            }
            out.flush();
            LOGGER.info("Telemetry session closed: {} ({} samples written, {} dropped)",
                    file, written.get(), dropped.get());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            LOGGER.error("Telemetry writer failed for {}", file, e);
        }
    }

    private void writeLine(BufferedWriter out, String line) throws IOException {
        out.write(line);
        out.write('\n');
        written.incrementAndGet();
    }
}
