package dev.monkeypatch.rctiming.decoderprotocol.timing;

import java.math.BigInteger;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Pure parser for the OpenStint decoder's text messages (ZeroMQ pub-sub), written from the published protocol page.
 *
 * <p>No Spring and no ZeroMQ: one message in, one {@link OpenStintMessage} out. Fields are space separated and read
 * by position; fields past the ones listed are reserved for future use and ignored. Anything malformed, short or of
 * an unknown type is skipped and counted, never thrown. Called from the source's own receive thread.
 */
public class OpenStintParser {

    private final AtomicLong skipped = new AtomicLong();

    /**
     * Parse one message.
     *
     * @param message the message text, one ZeroMQ frame
     * @return the message, or empty when it is malformed or of a type this parser does not know (counted in
     *         {@link #skippedCount()})
     */
    public Optional<OpenStintMessage> parse(String message) {
        Optional<OpenStintMessage> result = Optional.empty();
        if (message != null) {
            String[] f = message.trim().split("\\s+");
            try {
                result = switch (f[0]) {
                    case "P" -> Optional.ofNullable(passing(f));
                    case "S" -> Optional.ofNullable(status(f));
                    case "T" -> Optional.ofNullable(timeSync(f));
                    case "L" -> Optional.ofNullable(learning(f));
                    default -> Optional.empty();
                };
            } catch (NumberFormatException e) {
                // falls through to the count below
            }
        }
        if (result.isEmpty()) skipped.incrementAndGet();
        return result;
    }

    /** Messages skipped as malformed or unknown since this parser was made; a health figure, not an error. */
    public long skippedCount() {
        return skipped.get();
    }

    private static OpenStintMessage passing(String[] f) {
        if (f.length < 8 || !validType(f[2])) return null;
        return new OpenStintMessage.Passing(timestamp(f[1]), f[2], id(f[3]), finite(f[4]), Integer.parseInt(f[5]),
                nonNegative(f[6]), finite(f[7]));
    }

    private static OpenStintMessage status(String[] f) {
        if (f.length < 7) return null;
        return new OpenStintMessage.Status(timestamp(f[1]), finite(f[2]), finite(f[3]), nonNegative(f[4]),
                nonNegative(f[5]), finite(f[6]));
    }

    private static OpenStintMessage timeSync(String[] f) {
        if (f.length < 5 || !validType(f[2])) return null;
        return new OpenStintMessage.TimeSync(timestamp(f[1]), f[2], id(f[3]), nonNegative(f[4]));
    }

    private static OpenStintMessage learning(String[] f) {
        if (f.length < 3) return null;
        return switch (f[2]) {
            case "START", "INTERRUPTED", "DONE", "RESET" -> new OpenStintMessage.Learning(timestamp(f[1]), f[2]);
            default -> null;
        };
    }

    private static boolean validType(String type) {
        return "OPN".equals(type) || "AMB".equals(type);
    }

    private static long timestamp(String s) {
        return nonNegative(s);
    }

    private static long nonNegative(String s) {
        long v = Long.parseLong(s);
        if (v < 0) throw new NumberFormatException("negative");
        return v;
    }

    /** A transponder id is a non-negative number of any width; it stays text, without leading zeros. */
    private static String id(String s) {
        BigInteger v = new BigInteger(s);
        if (v.signum() < 0) throw new NumberFormatException("negative id");
        return v.toString();
    }

    private static double finite(String s) {
        double v = Double.parseDouble(s);
        if (!Double.isFinite(v)) throw new NumberFormatException("not finite");
        return v;
    }
}
