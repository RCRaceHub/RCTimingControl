package dev.monkeypatch.rctiming.domain.dayplan;

import dev.monkeypatch.rctiming.domain.format.BumpUpConfig;
import dev.monkeypatch.rctiming.domain.format.PointsFinalsConfig;
import dev.monkeypatch.rctiming.domain.format.RaceFormatConfig;

import java.util.Collection;

/**
 * How many rounds of heats a class group runs in a span. A qualifying span runs each class's own
 * {@code qualifyingHeats} from its race format, so a 2WD class can run 3 rounds and a 4WD class 4 in the same span;
 * the group's own Rounds number is used only where the format gives none (a span that is not qualifying, or a format
 * without qualifying heats such as Timed or Shikabane). Pure, and shared by the span length estimate and the round
 * generator so that the two always agree.
 */
public final class SpanRounds {

    /** The most rounds a group's own Rounds box allows. */
    public static final int MAX_GROUP_ROUNDS = 10;

    /** A ceiling on a format's qualifying heats, as the estimate has always had, against a hand-made huge number. */
    private static final int MAX_FORMAT_ROUNDS = 100;

    private SpanRounds() {
    }

    /**
     * The rounds for one class, or for the classes of a group that races together (the most any of them asks for).
     *
     * @param type        the span's type
     * @param groupRounds the group's own Rounds number, 1 or more
     * @param formats     the formats of the classes concerned; null entries are ignored
     * @return 1 or more: the formats' qualifying heats (at most {@value #MAX_FORMAT_ROUNDS}), else the group's rounds
     */
    public static int of(SpanType type, int groupRounds, Collection<RaceFormatConfig> formats) {
        int own = 0;
        if (type == SpanType.QUALIFYING) {
            for (RaceFormatConfig format : formats) {
                own = Math.max(own, qualifyingHeats(format));
            }
        }
        return own > 0 ? Math.min(own, MAX_FORMAT_ROUNDS) : Math.max(1, Math.min(groupRounds, MAX_GROUP_ROUNDS));
    }

    /** The qualifying heats a format asks for; 0 when it has none. */
    static int qualifyingHeats(RaceFormatConfig format) {
        return switch (format) {
            case BumpUpConfig b -> b.qualifyingHeats();
            case PointsFinalsConfig p -> p.qualifyingHeats();
            case null, default -> 0;
        };
    }
}
