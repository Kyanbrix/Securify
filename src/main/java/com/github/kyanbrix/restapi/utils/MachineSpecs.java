package com.github.kyanbrix.restapi.utils;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Machine details sent by the login page. They come from the user, so they are cleaned before use. */
public final class MachineSpecs {

    /** Accepted keys, in display order, with their labels. */
    private static final Map<String, String> LABELS = new LinkedHashMap<>();

    static {
        LABELS.put("os", "OS");
        LABELS.put("browser", "Browser");
        LABELS.put("screen", "Screen");
        LABELS.put("timezone", "Timezone");
        LABELS.put("language", "Language");
        LABELS.put("cores", "CPU cores");
        LABELS.put("memory", "Memory");
        LABELS.put("gpu", "GPU");
    }

    private static final int MAX_INPUT_LENGTH = 2000;
    private static final int MAX_VALUE_LENGTH = 80;
    private static final int MAX_SUMMARY_LENGTH = 200;
    /** Control, invisible-format (e.g. right-to-left override) and line/paragraph separator characters. */
    private static final Pattern CONTROL_CHARS = Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]");
    private static final Pattern MARKDOWN_CHARS = Pattern.compile("([\\\\_*~`|])");
    // No HTML escaping: it would turn each < into \\u003c and push the stored JSON past the column length
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private MachineSpecs() {
    }

    /** Only known keys with plain values, each cleaned and capped; null if the input is unusable. */
    public static String sanitize(String rawJson) {
        if (rawJson == null || rawJson.length() > MAX_INPUT_LENGTH) {
            return null;
        }
        JsonObject input;
        try {
            JsonElement parsed = JsonParser.parseString(rawJson);
            if (!parsed.isJsonObject()) {
                return null;
            }
            input = parsed.getAsJsonObject();
        } catch (JsonParseException | IllegalStateException e) {
            return null;
        }

        Map<String, String> cleaned = new LinkedHashMap<>();
        for (String key : LABELS.keySet()) {
            JsonElement value = input.get(key);
            if (value == null || !value.isJsonPrimitive()) {
                continue;
            }
            String text = CONTROL_CHARS.matcher(value.getAsString()).replaceAll("").trim();
            if (text.length() > MAX_VALUE_LENGTH) {
                text = text.substring(0, MAX_VALUE_LENGTH);
            }
            if (!text.isEmpty()) {
                cleaned.put(key, text);
            }
        }
        return GSON.toJson(cleaned);
    }

    /**
     * One "Label: `value`" line per known key, for the staff flag; "Not collected" if there are none.
     * Values are shown as inline code (backticks removed) so links, mentions and markdown in them don't render.
     */
    public static String render(String cleanedJson) {
        JsonObject specs = parseObject(cleanedJson);
        if (specs == null) {
            return "Not collected";
        }

        StringBuilder lines = new StringBuilder();
        LABELS.forEach((key, label) -> {
            JsonElement value = specs.get(key);
            if (value != null && value.isJsonPrimitive()) {
                if (!lines.isEmpty()) lines.append('\n');
                lines.append(label).append(": `").append(value.getAsString().replace("`", "")).append('`');
            }
        });
        return lines.isEmpty() ? "Not collected" : lines.toString();
    }

    /**
     * One compact line, e.g. "`Windows · Chrome 158 · 1920x1080 @1x · 12 cores`", capped at 200 characters,
     * used for matched accounts in the staff flag; "no specs recorded" if there are none.
     */
    public static String summary(String cleanedJson) {
        JsonObject specs = parseObject(cleanedJson);
        List<String> parts = new ArrayList<>();
        if (specs != null) {
            for (String key : LABELS.keySet()) {
                JsonElement value = specs.get(key);
                if (value != null && value.isJsonPrimitive()) {
                    String text = value.getAsString().replace("`", "");
                    parts.add(key.equals("cores") ? text + " cores" : text);
                }
            }
        }
        if (parts.isEmpty()) {
            return "no specs recorded";
        }
        String joined = String.join(" · ", parts);
        if (joined.length() > MAX_SUMMARY_LENGTH) {
            joined = joined.substring(0, MAX_SUMMARY_LENGTH - 1) + "…";
        }
        return "`" + joined + "`";
    }

    private static JsonObject parseObject(String cleanedJson) {
        if (cleanedJson == null) {
            return null;
        }
        try {
            JsonElement parsed = JsonParser.parseString(cleanedJson);
            return parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        } catch (JsonParseException | IllegalStateException e) {
            return null;
        }
    }

    /** Escapes Discord markdown characters so user text can't change formatting. */
    public static String escapeMarkdown(String text) {
        return text == null ? "unknown" : MARKDOWN_CHARS.matcher(text).replaceAll("\\\\$1");
    }
}
