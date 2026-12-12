package ru.itmo.highload.hw3.hadoop;

import java.io.BufferedOutputStream;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.SplittableRandom;

public final class EventsGenerator {
    private static final String[] TYPES = {"view", "click", "add_to_cart", "purchase", "refund"};
    private static final long START_TIME = Instant.parse("2026-09-01T00:00:00Z").getEpochSecond();
    private static final String MALFORMED_ROWS = """
            missing-columns
            1,1,view,bad-timestamp,0.00
            2,1,purchase,2026-09-01T00:00:00Z,1.001
            """;

    public static void main(String[] args) throws IOException {
        long minBytes = Long.parseLong(args[0]);
        SplittableRandom random = new SplittableRandom(42);
        try (var output = new BufferedOutputStream(new FileOutputStream(FileDescriptor.out), 64 * 1024)) {
            byte[] malformed = MALFORMED_ROWS.getBytes(StandardCharsets.UTF_8);
            output.write(malformed);
            long written = malformed.length;

            for (long id = 1; written < minBytes; id++) {
                int type = random.nextInt(TYPES.length);
                int userId = random.nextInt(1, 100_001);
                long cents = type < 2 ? 0 : random.nextLong(100, 50_000);
                var timestamp = Instant.ofEpochSecond(START_TIME + id % 86_400);
                byte[] row = (id + "," + userId + "," + TYPES[type] + "," + timestamp
                        + "," + BigDecimal.valueOf(cents, 2).toPlainString() + "\n")
                        .getBytes(StandardCharsets.UTF_8);
                output.write(row);
                written += row.length;
            }
        }
    }
}
