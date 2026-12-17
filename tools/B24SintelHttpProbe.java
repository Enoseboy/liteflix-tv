package app.liteflix.tv;

import java.io.IOException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Runs with javac/java (17+); reads only 3 KiB from one licensed HTTPS asset. */
public final class B24SintelHttpProbe {
    private static final int LENGTH = 1024;

    private static String sample(long at) throws Exception {
        long began = System.nanoTime();
        SintelRange range = SintelRange.request(SintelRange.URL, at, LENGTH);
        try (SintelTransport.Window stream = SintelTransport.open(range)) {
            long headerMs = elapsed(began);
            byte[] buffer = new byte[LENGTH];
            int read = 0;
            while (read < buffer.length) {
                int n = stream.read(buffer, read, buffer.length - read);
                if (n <= 0) throw new IOException("B24_SHORT_RANGE");
                read += n;
            }
            if (stream.read(buffer, 0, 1) != -1) throw new IOException("B24_EXCESS_RANGE");
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(buffer));
            String cipher = stream.cipher();
            if (cipher == null || !cipher.matches("[A-Z0-9_]{5,120}")) {
                throw new IOException("B24_TLS_NOT_REPORTED");
            }
            return String.format(Locale.ROOT,
                    "{\"first\":%d,\"last\":%d,\"total\":%d,\"status\":206,\"bytesRead\":%d,"
                    + "\"headerMs\":%d,\"elapsedMs\":%d,\"cipher\":\"%s\",\"sha256\":\"%s\"}",
                    range.first, range.last, SintelRange.SIZE, read, headerMs, elapsed(began), cipher, hash);
        }
    }

    private static long elapsed(long t) { return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t); }

    public static void main(String[] args) {
        if (args.length != 0) {
            System.err.println("This probe accepts no inputs (including URLs)"); System.exit(2);
        }
        String started = Instant.now().toString();
        long[] offsets = {0, SintelRange.SIZE / 2, SintelRange.SIZE - LENGTH};
        String[] results = new String[offsets.length];
        int finished = 0;
        String problem = null;
        for (int i = 0; i < offsets.length; i++) {
            try {
                results[i] = sample(offsets[i]);
                finished++;
            } catch (Exception e) {
                String detail = e.getMessage();
                problem = detail != null && detail.matches("B2[34]_[A-Z0-9_]+")
                        ? detail : e.getClass().getSimpleName();
                break;
            }
        }
        System.out.printf(Locale.ROOT,
                "{\"utc\":\"%s\",\"scope\":\"desktop JVM transport only\",\"requestedRanges\":3,"
                + "\"completedRanges\":%d,\"failure\":%s,\"ranges\":[%s]}%n",
                started, finished, problem == null ? "null" : "\"" + problem + "\"",
                String.join(",", java.util.Arrays.copyOf(results, finished)));
        if (problem != null) System.exit(1);
    }
}
