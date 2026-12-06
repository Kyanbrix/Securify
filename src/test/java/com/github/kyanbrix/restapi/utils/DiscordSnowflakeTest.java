package com.github.kyanbrix.restapi.utils;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class DiscordSnowflakeTest {

    @Test
    void createdAtDecodesSnowflake() {
        // Example from Discord's API docs
        assertThat(DiscordSnowflake.createdAt("175928847299117063"))
                .isEqualTo(Instant.parse("2016-04-30T11:18:25.796Z"));
    }

    @Test
    void describeAge() {
        Instant now = Instant.parse("2026-12-06T00:00:00Z");
        assertThat(DiscordSnowflake.describeAge(now.minus(Duration.ofHours(5)), now)).isEqualTo("less than a day");
        assertThat(DiscordSnowflake.describeAge(now.minus(Duration.ofDays(1)), now)).isEqualTo("1 day");
        assertThat(DiscordSnowflake.describeAge(now.minus(Duration.ofDays(3)), now)).isEqualTo("3 days");
        assertThat(DiscordSnowflake.describeAge(now.minus(Duration.ofDays(90)), now)).isEqualTo("3 months");
        assertThat(DiscordSnowflake.describeAge(now.minus(Duration.ofDays(800)), now)).isEqualTo("2 years");
    }
}
