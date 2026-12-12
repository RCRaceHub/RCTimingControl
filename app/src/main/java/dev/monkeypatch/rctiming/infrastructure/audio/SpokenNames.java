package dev.monkeypatch.rctiming.infrastructure.audio;

import dev.monkeypatch.rctiming.domain.club.ClubAudioSettings.NameStyle;
import dev.monkeypatch.rctiming.domain.competitor.SpeechName;

import java.util.Collection;
import java.util.Locale;

/**
 * What a call says for a driver under a {@link NameStyle}: the one place the announcer's name choices are made, so
 * the grid clips, the stagger and finish calls and the running order all agree. Pure, no state; called on the timing
 * thread, request threads and the clip-making thread.
 */
public final class SpokenNames {

    private SpokenNames() {
    }

    /**
     * The words naming a driver in {@code style}. {@code everyone} is every driver's spoken name in the same heat, so
     * two drivers who share a first name are told apart by their surname's initial. {@link NameStyle#NUMBER} and
     * {@link NameStyle#NONE} give an empty text: the caller says the car number, or nothing, instead.
     */
    public static String name(NameStyle style, String speechName, Collection<String> everyone) {
        String full = speechName == null ? "" : speechName.strip();
        if (style == NameStyle.NUMBER || style == NameStyle.NONE) {
            return "";
        }
        if (style == NameStyle.FULL) {
            return full;
        }
        String first = SpeechName.firstName(full);
        if (first.isEmpty()) {
            return full;
        }
        long sharing = everyone.stream().filter(other -> other != null
                && SpeechName.firstName(other.strip()).toLowerCase(Locale.ROOT).equals(first.toLowerCase(Locale.ROOT)))
                .count();
        String initial = surnameInitial(full);
        return sharing > 1 && !initial.isEmpty() ? first + " " + initial : first;
    }

    /**
     * The call for one driver where cars have numbers (the stagger start): "Car 3, Alex." In
     * {@link NameStyle#NUMBER} it is "Car 3." and a car with no number is called by first name instead, so the
     * call is never empty.
     */
    public static String numberedCall(NameStyle style, String carNumber, String speechName, Collection<String> everyone) {
        boolean hasNumber = carNumber != null && !carNumber.isBlank();
        if (style == NameStyle.NUMBER && hasNumber) {
            return "Car " + carNumber + ".";
        }
        NameStyle named = style == NameStyle.NUMBER || style == NameStyle.NONE ? NameStyle.FIRST : style;
        String name = name(named, speechName, everyone);
        return (hasNumber ? "Car " + carNumber + ", " : "") + name + ".";
    }

    private static String surnameInitial(String full) {
        String[] words = full.split("\\s+");
        if (words.length < 2) {
            return "";
        }
        String last = words[words.length - 1];
        return last.isEmpty() ? "" : last.substring(0, 1).toUpperCase(Locale.ROOT);
    }
}
