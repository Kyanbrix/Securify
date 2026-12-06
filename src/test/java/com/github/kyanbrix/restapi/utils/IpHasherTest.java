package com.github.kyanbrix.restapi.utils;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;

import static org.assertj.core.api.Assertions.assertThat;

class IpHasherTest {

    @Test
    void sameIpSameHash() {
        assertThat(new IpHasher("s").hash("1.2.3.4"))
                .isEqualTo(new IpHasher("s").hash("1.2.3.4"))
                .matches("[0-9a-f]{64}");
    }

    @Test
    void saltChangesHash() {
        assertThat(new IpHasher("a").hash("1.2.3.4")).isNotEqualTo(new IpHasher("b").hash("1.2.3.4"));
    }

    @Test
    void hashDoesNotContainIp() {
        assertThat(new IpHasher("s").hash("10.0.0.1")).doesNotContain("10.0.0.1");
    }

    @ParameterizedTest
    @NullAndEmptySource
    void blankSaltDisablesHashing(String salt) {
        assertThat(new IpHasher(salt).hash("1.2.3.4")).isNull();
    }

    @ParameterizedTest
    @NullAndEmptySource
    void blankIpGivesNull(String ip) {
        assertThat(new IpHasher("s").hash(ip)).isNull();
    }
}
