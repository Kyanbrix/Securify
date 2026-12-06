package com.github.kyanbrix.restapi.service;

import com.github.kyanbrix.restapi.VerificationRecord;
import com.github.kyanbrix.restapi.repository.VerificationRecordRepository;
import com.github.kyanbrix.restapi.utils.MachineSpecs;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AltDetectionServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-06T00:00:00Z");
    /** Created 2026-12-03, 3 days before NOW. */
    private static final String NEW_ID = "1577836766822400000";
    /** Created 2016-04-30, 10 years before NOW. */
    private static final String OLD_ID = "175928847299117063";
    private static final String FOOTER =
            "Signals can match different people (identical phones, shared Wi-Fi). Check before acting.";

    @Mock
    private VerificationRecordRepository repo;

    @Mock
    private DiscordWebhookService webhook;

    private AltDetectionService service;

    @BeforeEach
    void setUp() {
        service = new AltDetectionService(repo, webhook, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void oldUnmatchedAccountIsSavedWithoutFlag() {
        service.recordVerification(OLD_ID, "u", "abc123", "hash1", null);

        verify(repo).save(any());
        verifyNoInteractions(webhook);
    }

    @Test
    void sameBrowserFlagged() {
        when(repo.findByVisitorIdAndDiscordUserIdNotOrderByVerifiedAtAsc("abc123", OLD_ID))
                .thenReturn(List.of(rec("100", "abc123", null)));

        service.recordVerification(OLD_ID, "u", "abc123", null, null);

        verify(webhook).sendWebhookMessage(argThat(json -> json.contains("Same browser fingerprint as") && json.contains("<@100>")));
    }

    @Test
    void sameNetworkFlagged() {
        when(repo.findByIpHashAndDiscordUserIdNotOrderByVerifiedAtAsc("hash1", OLD_ID))
                .thenReturn(List.of(rec("100", null, "hash1")));

        service.recordVerification(OLD_ID, "u", null, "hash1", null);

        verify(webhook).sendWebhookMessage(argThat(json -> json.contains("Same network as") && json.contains("<@100>")));
        verify(repo, never()).findByVisitorIdAndDiscordUserIdNotOrderByVerifiedAtAsc(any(), any());
    }

    @Test
    void newAccountFlaggedAlone() {
        service.recordVerification(NEW_ID, "u", null, null, null);

        verify(webhook).sendWebhookMessage(argThat(json -> json.contains("New account") && json.contains("3 days old")));
    }

    @Test
    void identicalRecordIsSkipped() {
        when(repo.findByDiscordUserId(OLD_ID)).thenReturn(List.of(rec(OLD_ID, "abc123", "hash1")));

        service.recordVerification(OLD_ID, "u", "abc123", "hash1", null);

        verify(repo, never()).save(any());
        verifyNoInteractions(webhook);
    }

    @Test
    void ownEarlierRecordsNeverMatch() {
        when(repo.findByDiscordUserId(OLD_ID)).thenReturn(List.of(rec(OLD_ID, "abc123", "OLDHASH")));

        service.recordVerification(OLD_ID, "u", "abc123", "hash2", null);

        verify(repo).save(any());
        verify(repo).findByVisitorIdAndDiscordUserIdNotOrderByVerifiedAtAsc("abc123", OLD_ID);
        verify(repo).findByIpHashAndDiscordUserIdNotOrderByVerifiedAtAsc("hash2", OLD_ID);
        verifyNoInteractions(webhook);
    }

    @Test
    void recordsWithoutBrowserIdOrIp() {
        service.recordVerification(OLD_ID, "u", null, null, null);

        verify(repo).save(argThat(r -> r.getVisitorId() == null && r.getIpHash() == null && r.getDiscordUserId().equals(OLD_ID)));
        verify(repo, never()).findByVisitorIdAndDiscordUserIdNotOrderByVerifiedAtAsc(any(), any());
        verify(repo, never()).findByIpHashAndDiscordUserIdNotOrderByVerifiedAtAsc(any(), any());
        verifyNoInteractions(webhook);
    }

    static Stream<String> invalidVisitorIds() {
        return Stream.of("<script>", "a b", "x".repeat(65));
    }

    @ParameterizedTest
    @MethodSource("invalidVisitorIds")
    void invalidVisitorIdTreatedAsMissing(String visitorId) {
        service.recordVerification(OLD_ID, "u", visitorId, null, null);

        verify(repo).save(argThat(r -> r.getVisitorId() == null));
    }

    @Test
    void otherAccountListedOncePerSignal() {
        when(repo.findByVisitorIdAndDiscordUserIdNotOrderByVerifiedAtAsc("abc123", OLD_ID))
                .thenReturn(List.of(rec("100", "abc123", "h1"), rec("100", "abc123", "h2")));
        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);

        service.recordVerification(OLD_ID, "u", "abc123", null, null);

        verify(webhook).sendWebhookMessage(json.capture());
        assertThat(json.getValue().split("<@100>", -1)).hasSize(2);
    }

    @Test
    void flagPayloadDoesNotPing() {
        Map<String, Object> payload = AltDetectionService.buildFlagPayload(
                rec(OLD_ID, null, null), List.of(rec("100", "abc123", null)), List.of(), false, NOW);

        assertThat(payload.get("allowed_mentions")).isEqualTo(Map.of("parse", List.of()));
    }

    @Test
    void flagPayloadCapsAtFivePerSignal() {
        List<VerificationRecord> seven = IntStream.rangeClosed(1, 7).mapToObj(i -> rec("10" + i, "abc123", null)).toList();

        String description = (String) embedOf(AltDetectionService.buildFlagPayload(
                rec(OLD_ID, null, null), seven, List.of(), false, NOW)).get("description");

        assertThat(description).contains("<@105>").doesNotContain("<@106>").contains("…and 2 more");
    }

    @Test
    void flagPayloadShowsSpecsField() {
        VerificationRecord newRecord = rec(OLD_ID, null, null);
        newRecord.setSpecs(MachineSpecs.sanitize("{\"os\":\"Windows\",\"gpu\":\"RTX_4090\"}"));

        Map<String, Object> embed = embedOf(AltDetectionService.buildFlagPayload(newRecord, List.of(), List.of(), true, NOW));

        assertThat(embed.get("fields")).isEqualTo(List.of(
                Map.of("name", "Machine specs", "value", "OS: `Windows`\nGPU: `RTX_4090`", "inline", false)));
    }

    @Test
    void flagPayloadNamesAccountsAndFooter() {
        VerificationRecord earlier = new VerificationRecord(null, OLD_ID, "old_user", "abc123", null, null, NOW);

        Map<String, Object> embed = embedOf(AltDetectionService.buildFlagPayload(
                rec(NEW_ID, "abc123", null), List.of(earlier), List.of(), true, NOW));

        assertThat((String) embed.get("description"))
                .contains("<@175928847299117063> — old\\_user (ID 175928847299117063, account 10 years old)")
                .contains("**New account** (3 days old)");
        assertThat(embed.get("footer")).isEqualTo(Map.of("text", FOOTER));
    }

    @Test
    void flagPayloadShowsMatchedAccountsSpecs() {
        VerificationRecord withSpecs = rec("100", null, "hash1");
        withSpecs.setSpecs(MachineSpecs.sanitize("{\"os\":\"Linux\",\"gpu\":\"AMD\"}"));
        VerificationRecord withoutSpecs = rec("200", null, "hash1");

        String description = (String) embedOf(AltDetectionService.buildFlagPayload(
                rec(OLD_ID, null, "hash1"), List.of(), List.of(withSpecs, withoutSpecs), false, NOW)).get("description");

        assertThat(description).containsPattern("<@100> — user100 \\(ID 100, account [^)]+\\)\n" +
                        " {2}↳ `Linux · AMD`")
                .containsPattern("<@200> — user200 \\(ID 200, account [^)]+\\)\n" +
                        " {2}↳ no specs recorded");
    }

    @Test
    void worstCaseFlagFitsDiscordEmbedLimits() {
        String worstSpecs = MachineSpecs.sanitize("{" + String.join(",", Stream.of("os", "browser", "screen", "timezone", "language", "cores", "memory", "gpu")
                .map(k -> "\"" + k + "\":\"" + "_".repeat(80) + "\"").toList()) + "}");
        List<VerificationRecord> matches = IntStream.rangeClosed(1, 9).mapToObj(i -> new VerificationRecord(null, "17592884729911706" + i, "_".repeat(32), "abc123", "hash1", worstSpecs, NOW)).toList();
        VerificationRecord newRecord = new VerificationRecord(null, NEW_ID, "_".repeat(32), "abc123", "hash1", worstSpecs, NOW);

        Map<String, Object> embed = embedOf(AltDetectionService.buildFlagPayload(newRecord, matches, matches, true, NOW));
        @SuppressWarnings("unchecked")
        Map<String, Object> field = ((List<Map<String, Object>>) embed.get("fields")).getFirst();
        String description = (String) embed.get("description");
        int total = ((String) embed.get("title")).length() + description.length() + ((String) field.get("name")).length()
                + ((String) field.get("value")).length() + FOOTER.length();

        assertThat(description).hasSizeLessThanOrEqualTo(4096);
        assertThat(total).isLessThanOrEqualTo(6000);
    }

    private static VerificationRecord rec(String discordUserId, String visitorId, String ipHash) {
        return new VerificationRecord(null, discordUserId, "user" + discordUserId, visitorId, ipHash, null, NOW.minusSeconds(86_400));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> embedOf(Map<String, Object> payload) {
        return ((List<Map<String, Object>>) payload.get("embeds")).getFirst();
    }
}
