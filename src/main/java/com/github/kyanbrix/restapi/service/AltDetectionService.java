package com.github.kyanbrix.restapi.service;

import com.github.kyanbrix.restapi.VerificationRecord;
import com.github.kyanbrix.restapi.repository.VerificationRecordRepository;
import com.github.kyanbrix.restapi.utils.DiscordSnowflake;
import com.github.kyanbrix.restapi.utils.MachineSpecs;
import com.google.gson.GsonBuilder;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Records every verification (browser ID, hashed network, machine specs) and flags possible alt accounts
 * to staff: same browser fingerprint, same network, or a brand-new account. Never blocks anyone.
 */
@Service
public class AltDetectionService {

    private static final Pattern VALID_VISITOR_ID = Pattern.compile("^[A-Za-z0-9]{1,64}$");
    private static final Duration NEW_ACCOUNT_AGE = Duration.ofDays(7);
    private static final int MAX_LISTED_ACCOUNTS = 5;
    private static final int FLAG_COLOR = 15548997; // Discord red
    private static final String FLAG_FOOTER =
            "Signals can match different people (identical phones, shared Wi-Fi). Check before acting.";

    private final VerificationRecordRepository repository;
    private final DiscordWebhookService webhookService;
    private final Clock clock;

    public AltDetectionService(VerificationRecordRepository repository, DiscordWebhookService webhookService, Clock clock) {
        this.repository = repository;
        this.webhookService = webhookService;
        this.clock = clock;
    }

    public void recordVerification(String discordUserId, String username, String visitorId, String ipHash, String specs) {
        String browserId = visitorId != null && VALID_VISITOR_ID.matcher(visitorId).matches() ? visitorId : null;

        boolean alreadyRecorded = repository.findByDiscordUserId(discordUserId).stream()
                .anyMatch(r -> Objects.equals(r.getVisitorId(), browserId) && Objects.equals(r.getIpHash(), ipHash));
        if (alreadyRecorded) {
            System.out.println("[alt-check] " + discordUserId + " already recorded for this browser and network");
            return;
        }

        List<VerificationRecord> sameBrowser = browserId == null ? List.of() : distinctAccounts(
                repository.findByVisitorIdAndDiscordUserIdNotOrderByVerifiedAtAsc(browserId, discordUserId));
        List<VerificationRecord> sameNetwork = ipHash == null ? List.of() : distinctAccounts(
                repository.findByIpHashAndDiscordUserIdNotOrderByVerifiedAtAsc(ipHash, discordUserId));
        Instant now = clock.instant();
        boolean newAccount = Duration.between(DiscordSnowflake.createdAt(discordUserId), now).compareTo(NEW_ACCOUNT_AGE) < 0;

        VerificationRecord record = new VerificationRecord(null, discordUserId, username, browserId, ipHash, specs, now);
        repository.save(record);
        System.out.println("[alt-check] saved " + discordUserId + "; browser matches: " + sameBrowser.size()
                + ", network matches: " + sameNetwork.size() + ", new account: " + newAccount);

        if (!sameBrowser.isEmpty() || !sameNetwork.isEmpty() || newAccount) {
            String json = new GsonBuilder().serializeNulls().disableHtmlEscaping().create()
                    .toJson(buildFlagPayload(record, sameBrowser, sameNetwork, newAccount, now));
            webhookService.sendWebhookMessage(json);
        }
    }

    static Map<String, Object> buildFlagPayload(VerificationRecord newRecord, List<VerificationRecord> sameBrowser,
                                                List<VerificationRecord> sameNetwork, boolean newAccount, Instant now) {
        StringBuilder description = new StringBuilder(describe(newRecord, now)).append('\n');
        appendSignal(description, "Same browser fingerprint as", sameBrowser, now);
        appendSignal(description, "Same network as", sameNetwork, now);
        if (newAccount) {
            description.append("\n**New account** (").append(age(newRecord.getDiscordUserId(), now)).append(" old)");
        }

        Map<String, Object> specsField = new LinkedHashMap<>();
        specsField.put("name", "Machine specs");
        specsField.put("value", MachineSpecs.render(newRecord.getSpecs()));
        specsField.put("inline", false);

        Map<String, Object> embed = new HashMap<>();
        embed.put("title", "Possible alt account");
        embed.put("color", FLAG_COLOR);
        embed.put("description", description.toString());
        embed.put("fields", List.of(specsField));
        embed.put("footer", Map.of("text", FLAG_FOOTER));

        Map<String, Object> payload = new HashMap<>();
        payload.put("content", null);
        payload.put("allowed_mentions", Map.of("parse", List.of()));
        payload.put("embeds", List.of(embed));
        return payload;
    }

    private static void appendSignal(StringBuilder description, String title, List<VerificationRecord> accounts, Instant now) {
        if (accounts.isEmpty()) {
            return;
        }
        description.append("\n**").append(title).append(":**");
        accounts.stream().limit(MAX_LISTED_ACCOUNTS).forEach(r -> description.append("\n• ").append(describe(r, now))
                .append("\n  ↳ ").append(MachineSpecs.summary(r.getSpecs())));
        if (accounts.size() > MAX_LISTED_ACCOUNTS) {
            description.append("\n…and ").append(accounts.size() - MAX_LISTED_ACCOUNTS).append(" more");
        }
    }

    /** Mention plus saved name and raw ID: a left/banned account's mention may not render. */
    private static String describe(VerificationRecord record, Instant now) {
        String userId = record.getDiscordUserId();
        return "<@" + userId + "> — " + MachineSpecs.escapeMarkdown(record.getUsername())
                + " (ID " + userId + ", account " + age(userId, now) + " old)";
    }

    /** One entry per account (the earliest), keeping the repository's earliest-first order. */
    private static List<VerificationRecord> distinctAccounts(List<VerificationRecord> records) {
        Map<String, VerificationRecord> byAccount = new LinkedHashMap<>();
        records.forEach(r -> byAccount.putIfAbsent(r.getDiscordUserId(), r));
        return new ArrayList<>(byAccount.values());
    }

    private static String age(String userId, Instant now) {
        return DiscordSnowflake.describeAge(DiscordSnowflake.createdAt(userId), now);
    }
}
