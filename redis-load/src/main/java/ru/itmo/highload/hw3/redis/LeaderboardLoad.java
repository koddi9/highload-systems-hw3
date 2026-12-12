package ru.itmo.highload.hw3.redis;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.Banner;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;

import java.time.Duration;
import java.util.Locale;
import java.util.SplittableRandom;
import java.util.UUID;

@SpringBootApplication
public class LeaderboardLoad implements CommandLineRunner {
    private static final int PLAYERS = 1_000;
    private static final int READ_INTERVAL = 100;

    private final StringRedisTemplate redis;
    private final int operations;

    public LeaderboardLoad(StringRedisTemplate redis, @Value("${lab.operations:10000}") int operations) {
        this.redis = redis;
        this.operations = operations;
    }

    @Override
    public void run(String... args) {
        if (operations <= 0) {
            throw new IllegalArgumentException("lab.operations must be positive");
        }

        String key = "hw3:leaderboard:" + UUID.randomUUID();
        ZSetOperations<String, String> scores = redis.opsForZSet();
        SplittableRandom random = new SplittableRandom(42);
        int writes = 0;
        int reads = 0;
        int errors = 0;
        long started = System.nanoTime();

        for (int operation = 0; operation < operations; operation++) {
            try {
                if (operation % READ_INTERVAL == READ_INTERVAL - 1) {
                    scores.reverseRangeWithScores(key, 0, 9);
                    reads++;
                } else {
                    int player = writes % PLAYERS + 1;
                    scores.add(key, "player-" + player, random.nextInt(100_000));
                    writes++;
                }
            } catch (DataAccessException ex) {
                errors++;
                if (errors == 1) {
                    System.err.println("Redis command failed: " + ex.getMessage());
                }
                if (ex instanceof RedisConnectionFailureException) {
                    break;
                }
            }
        }

        double seconds = (System.nanoTime() - started) / 1_000_000_000.0;
        System.out.println("Leaderboard key: " + key);
        System.out.printf(Locale.ROOT, "Planned: %d  Attempted: %d  OK: %d  Errors: %d%n",
                operations, writes + reads + errors, writes + reads, errors);
        System.out.printf(Locale.ROOT, "ZADD: %d  ZREVRANGE: %d  Duration: %.3f s  Throughput: %.0f ops/s%n",
                writes, reads, seconds, (writes + reads) / seconds);

        if (writes > 0) {
            redis.expire(key, Duration.ofHours(1));
            System.out.println("Top 10 (ZREVRANGE WITHSCORES):");
            int rank = 1;
            for (var entry : scores.reverseRangeWithScores(key, 0, 9)) {
                System.out.printf(Locale.ROOT, "%2d  %-12s %7.0f%n", rank++, entry.getValue(), entry.getScore());
            }
        }
        if (errors > 0) {
            throw new IllegalStateException("Load completed with Redis errors");
        }
    }

    public static void main(String[] args) {
        new SpringApplicationBuilder(LeaderboardLoad.class)
                .web(WebApplicationType.NONE)
                .bannerMode(Banner.Mode.OFF)
                .run(args)
                .close();
    }
}
