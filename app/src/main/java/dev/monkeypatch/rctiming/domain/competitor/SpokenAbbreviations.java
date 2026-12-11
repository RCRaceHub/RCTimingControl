package dev.monkeypatch.rctiming.domain.competitor;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Spells out the abbreviations RC clubs put in class and race names, so the speech engine says "two wheel drive
 * buggy" for "2WD Buggy" and not "2 W D buggy".
 * <p>
 * It works on the final announcement text, so every spoken line gets it: the Piper clips (through
 * {@code PiperTtsClient}), the cues sent to the announcer's browser for its fallback voice, and the driver voice. It
 * changes only what is spoken, never what is displayed or exported. Pure and thread-safe; it is idempotent, since its
 * output holds none of the abbreviations. A built-in list only: a club-editable list is left until a club asks.
 */
public final class SpokenAbbreviations {

    /** Not inside a longer word or number, so "2WDX" and "12WD" are left alone. */
    private static final String START = "(?<![\\p{L}\\p{N}])";
    private static final String END = "(?![\\p{L}\\p{N}])";

    private static final Map<Pattern, String> WORDS = new LinkedHashMap<>();
    /** Motor turns, "17.5T" or "13.5 T", which the engine would read as "17.5 tea". */
    private static final Pattern TURNS = Pattern.compile(START + "(\\d{1,2}(?:\\.5)?)\\s?T" + END);

    static {
        word("2\\s?WD", "two wheel drive");
        word("4\\s?WD", "four wheel drive");
        word("4\\s?[x×]\\s?4", "four by four");
        word("2\\s?[x×]\\s?4", "two by four");
        word("1/10(?:th)?", "one tenth");
        word("1/8(?:th)?", "one eighth");
        word("1/12(?:th)?", "one twelfth");
        word("1/18(?:th)?", "one eighteenth");
        word("SCT", "short course truck");
        word("RTR", "ready to run");
        word("DNF", "did not finish");
        word("DNS", "did not start");
        word("DSQ|DQ", "disqualified");
        word("TQ", "top qualifier");
    }

    private SpokenAbbreviations() {
    }

    private static void word(String regex, String spoken) {
        WORDS.put(Pattern.compile(START + "(?:" + regex + ")" + END, Pattern.CASE_INSENSITIVE), spoken);
    }

    /** The text with each known abbreviation spelled out; null and blank text come back unchanged. */
    public static String expand(String text) {
        if (text == null || text.isBlank()) {
            return text;
        }
        String out = text;
        for (Map.Entry<Pattern, String> e : WORDS.entrySet()) {
            out = e.getKey().matcher(out).replaceAll(Matcher.quoteReplacement(e.getValue()));
        }
        return TURNS.matcher(out).replaceAll("$1 turn");
    }
}
