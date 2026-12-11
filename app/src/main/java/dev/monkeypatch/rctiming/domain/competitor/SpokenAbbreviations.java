package dev.monkeypatch.rctiming.domain.competitor;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Spells out the abbreviations RC clubs put in class and race names, so the speech engine says "two wheel drive
 * buggy" for "2WD Buggy" and not "2 W D buggy" (AUDIO-29).
 * <p>
 * It works on the final announcement text, so every spoken line gets it: the Piper clips (through
 * {@code PiperTtsClient}), the cues sent to the announcer's browser for its fallback voice, and the driver voice. It
 * changes only what is spoken, never what is displayed or exported.
 * <p>
 * The list is the club's own, edited under Admin &rarr; Audio and loaded by {@code SpokenAbbreviationsService} at
 * start-up and on each save through {@link #use}; until a club saves one, {@link #DEFAULTS} apply. It is held in a
 * static because the callers are static factories and records; the list is immutable once set and swapped
 * atomically, so any thread (timing, request, STOMP) may call {@link #expand} while it is replaced. Entries match
 * whole words, ignoring case. Motor turns ("17.5T") are always spelled out. Idempotent when no entry's spoken form
 * holds another's written form.
 */
public final class SpokenAbbreviations {

    /** One abbreviation as written in a name, and what to say. */
    public record Entry(String written, String spoken) {
    }

    /** What a club has until it saves its own list. */
    public static final List<Entry> DEFAULTS = List.of(
            new Entry("2WD", "two wheel drive"),
            new Entry("2 WD", "two wheel drive"),
            new Entry("4WD", "four wheel drive"),
            new Entry("4 WD", "four wheel drive"),
            new Entry("4x4", "four by four"),
            new Entry("2x4", "two by four"),
            new Entry("1/10", "one tenth"),
            new Entry("1/8", "one eighth"),
            new Entry("1/12", "one twelfth"),
            new Entry("1/18", "one eighteenth"),
            new Entry("1/10th", "one tenth"),
            new Entry("1/8th", "one eighth"),
            new Entry("1/12th", "one twelfth"),
            new Entry("1/18th", "one eighteenth"),
            new Entry("SCT", "short course truck"),
            new Entry("RTR", "ready to run"),
            new Entry("DNF", "did not finish"),
            new Entry("DNS", "did not start"),
            new Entry("DQ", "disqualified"),
            new Entry("DSQ", "disqualified"),
            new Entry("TQ", "top qualifier"));

    /** Not inside a longer word or number, so "2WDX" and "12WD" are left alone. */
    private static final String START = "(?<![\\p{L}\\p{N}])";
    private static final String END = "(?![\\p{L}\\p{N}])";

    /** Motor turns, "17.5T" or "13.5 T", which the engine would read as "17.5 tea". */
    private static final Pattern TURNS = Pattern.compile(START + "(\\d{1,2}(?:\\.5)?)\\s?T" + END);

    private record Rule(Pattern pattern, String replacement) {
    }

    private static volatile List<Rule> rules = compile(DEFAULTS);

    private SpokenAbbreviations() {
    }

    /** Makes this the list in use, longest written form first so "2 WD" is not caught by a shorter entry. */
    public static void use(List<Entry> entries) {
        rules = compile(entries);
    }

    private static List<Rule> compile(List<Entry> entries) {
        return entries.stream()
                .filter(e -> e.written() != null && !e.written().isBlank() && e.spoken() != null)
                .sorted(Comparator.comparingInt((Entry e) -> e.written().length()).reversed())
                .map(e -> new Rule(
                        Pattern.compile(START + Pattern.quote(e.written().trim().toLowerCase(Locale.ROOT)) + END,
                                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
                        Matcher.quoteReplacement(e.spoken().trim())))
                .toList();
    }

    /** The text with each abbreviation spelled out; null and blank text come back unchanged. */
    public static String expand(String text) {
        if (text == null || text.isBlank()) {
            return text;
        }
        String out = text;
        for (Rule rule : rules) {
            out = rule.pattern().matcher(out).replaceAll(rule.replacement());
        }
        return TURNS.matcher(out).replaceAll("$1 turn");
    }
}
