package com.github.kyanbrix.restapi.utils;

import java.time.Duration;
import java.time.Instant;

/** Helpers for Discord IDs ("snowflakes"), which encode their creation time. */
public final class DiscordSnowflake {

    private static final long DISCORD_EPOCH_MS = 1420070400000L;

    private DiscordSnowflake() {
    }

    /** When the account (or any Discord object) with this ID was created. */
    public static Instant createdAt(String userId) {
        return Instant.ofEpochMilli((Long.parseUnsignedLong(userId) >> 22) + DISCORD_EPOCH_MS);
    }

    /** Rough, human-friendly age such as "3 days", "4 months" or "2 years". */
    public static String describeAge(Instant createdAt, Instant now) {
        long days = Duration.between(createdAt, now).toDays();
        if (days < 1) return "less than a day";
        if (days < 60) return plural(days, "day");
        if (days < 730) return plural(days / 30, "month");
        return plural(days / 365, "year");
    }

    private static String plural(long n, String unit) {
        return n + " " + unit + (n == 1 ? "" : "s");
    }
}
