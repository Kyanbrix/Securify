package com.github.kyanbrix.restapi.utils;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MachineSpecsTest {

    @Test
    void keepsKnownKeysDropsUnknown() {
        String cleaned = MachineSpecs.sanitize("{\"os\":\"Linux\",\"evil\":\"x\",\"cores\":8}");

        assertThat(cleaned).contains("\"os\":\"Linux\"").contains("\"cores\":\"8\"").doesNotContain("evil");
    }

    @Test
    void capsValuesAt80Chars() {
        String rendered = MachineSpecs.render(MachineSpecs.sanitize("{\"gpu\":\"" + "g".repeat(200) + "\"}"));

        assertThat(rendered).isEqualTo("GPU: `" + "g".repeat(80) + "`");
    }

    @Test
    void stripsControlCharacters() {
        String rendered = MachineSpecs.render(MachineSpecs.sanitize("{\"os\":\"Lin\\nux\\u0000\"}"));

        assertThat(rendered).isEqualTo("OS: `Linux`");
    }

    @Test
    void rejectsInvalidOrHugeInput() {
        assertThat(MachineSpecs.sanitize("not json")).isNull();
        assertThat(MachineSpecs.sanitize("[1,2]")).isNull();
        assertThat(MachineSpecs.sanitize("{\"os\":\"" + "a".repeat(2000) + "\"}")).isNull();
        assertThat(MachineSpecs.sanitize(null)).isNull();
    }

    @Test
    void nestedValuesAreDropped() {
        assertThat(MachineSpecs.sanitize("{\"os\":{\"a\":1},\"cores\":4}")).doesNotContain("os").contains("cores");
    }

    @Test
    void renderOrdersAndEscapes() {
        String rendered = MachineSpecs.render(MachineSpecs.sanitize("{\"gpu\":\"RTX_4090\",\"os\":\"Windows\"}"));

        assertThat(rendered).isEqualTo("OS: `Windows`\nGPU: `RTX_4090`");
    }

    private static String allKeys(String value) {
        return "{" + String.join(",", java.util.stream.Stream.of("os", "browser", "screen", "timezone", "language", "cores", "memory", "gpu")
                .map(k -> "\"" + k + "\":\"" + value + "\"").toList()) + "}";
    }

    @Test
    void worstCaseCleanedSpecsFitTheDatabaseColumn() {
        // HTML-escaping (< becomes \u003c) used to blow 734 chars up to 3934 and break the save
        String cleaned = MachineSpecs.sanitize(allKeys("<&'=\\\"".repeat(14)));

        assertThat(cleaned).isNotNull().hasSizeLessThanOrEqualTo(2000);
    }

    @Test
    void worstCaseRenderFitsDiscordFieldLimit() {
        assertThat(MachineSpecs.render(MachineSpecs.sanitize(allKeys("_".repeat(80))))).hasSizeLessThanOrEqualTo(1024);
        assertThat(MachineSpecs.render(MachineSpecs.sanitize(allKeys("`".repeat(80))))).hasSizeLessThanOrEqualTo(1024);
    }

    @Test
    void linksAndMentionsAreNotClickable() {
        String rendered = MachineSpecs.render(MachineSpecs.sanitize(
                "{\"os\":\"[Click to review](https://evil.example)\",\"gpu\":\"a`b <@&123> @everyone\"}"));

        assertThat(rendered).isEqualTo("OS: `[Click to review](https://evil.example)`\nGPU: `ab <@&123> @everyone`");
    }

    @Test
    void stripsInvisibleUnicodeControls() {
        String rendered = MachineSpecs.render(MachineSpecs.sanitize("{\"os\":\"Lin\u202Eux\u2028\u0085\u200B\"}"));

        assertThat(rendered).isEqualTo("OS: `Linux`");
    }

    @Test
    void renderNotCollected() {
        assertThat(MachineSpecs.render(null)).isEqualTo("Not collected");
        assertThat(MachineSpecs.render("{}")).isEqualTo("Not collected");
    }

    @Test
    void summaryJoinsValuesInOrder() {
        String summary = MachineSpecs.summary(MachineSpecs.sanitize("{\"gpu\":\"R`TX\",\"os\":\"Windows\",\"cores\":8}"));

        assertThat(summary).isEqualTo("`Windows · 8 cores · RTX`");
    }

    @Test
    void summaryIsCappedAt200Chars() {
        String summary = MachineSpecs.summary(MachineSpecs.sanitize(allKeys("a".repeat(80))));

        assertThat(summary).hasSize(202).startsWith("`").endsWith("…`");
    }

    @Test
    void summaryNotCollected() {
        assertThat(MachineSpecs.summary(null)).isEqualTo("no specs recorded");
        assertThat(MachineSpecs.summary("{}")).isEqualTo("no specs recorded");
    }
}
