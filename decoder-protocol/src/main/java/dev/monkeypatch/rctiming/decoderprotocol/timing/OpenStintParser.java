package dev.monkeypatch.rctiming.decoderprotocol.timing;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;

/**
 * Pure parser for the OpenStint decoder's text messages (ZeroMQ pub-sub), written from the published protocol page.
 *
 * <p>No Spring and no ZeroMQ: one message in, one {@link OpenStintMessage} out. Fields are space separated and read
 * by position; fields past the ones listed are reserved for future use and ignored. Numbers must be plain ASCII
 * (digits, an optional minus and decimal point on the float fields); anything else, a short message, an oversized
 * frame or a bad transponder type is skipped and counted, never thrown. For {@code L} only the event name is
 * checked. Safe to call from any thread; the source calls it from its receive thread.
 */
public class OpenStintParser {

    /** Longest message read; real ones are under 100 characters, so anything longer is junk from the network. */
    static final int MAX_MESSAGE_LENGTH = 256;

    /** A decoder timestamp: up to 13 digits of milliseconds (over 300 years of uptime), so times 1000 cannot overflow. */
    private static final Pattern TIMESTAMP = Pattern.compile("[0-9]{1,13}");
    private static final Pattern UINT = Pattern.compile("[0-9]{1,18}");
    private static final Pattern ID = Pattern.compile("[0-9]{1,20}");
    private static final Pattern DECIMAL = Pattern.compile("-?[0-9]{1,15}(\\.[0-9]{1,15})?");

    private final AtomicLong skipped = new AtomicLong();
    private final AtomicLong unknown = new AtomicLong();

    /**
     * Parse one message.
     *
     * @param message the message text, one ZeroMQ frame
     * @return the message, or empty when it is malformed (counted in {@link #skippedCount()}) or of a type this
     *         parser does not know (counted in {@link #unknownCount()})
     */
    public Optional<OpenStintMessage> parse(String message) {
        if (message == null || message.length() > MAX_MESSAGE_LENGTH || message.isBlank()) {
            skipped.incrementAndGet();
            return Optional.empty();
        }
        String[] f = message.trim().split("\\s+", 10);
        OpenStintMessage m;
        switch (f[0]) {
            case "P" -> m = passing(f);
            case "S" -> m = status(f);
            case "T" -> m = timeSync(f);
            case "L" -> m = learning(f);
            default -> {
                unknown.incrementAndGet();
                return Optional.empty();
            }
        }
        if (m == null) skipped.incrementAndGet();
        return Optional.ofNullable(m);
    }

    /** Messages of a known type that were malformed or oversized, since this parser was made. */
    public long skippedCount() {
        return skipped.get();
    }

    /** Messages of a type this parser does not know (a newer decoder may add some), since this parser was made. */
    public long unknownCount() {
        return unknown.get();
    }

    private static OpenStintMessage passing(String[] f) {
        if (f.length < 8 || !validType(f[2]) || !ID.matcher(f[3]).matches() || !decimal(f[4]) || !decimal(f[7])
                || !ts(f[1]) || !uint(f[5]) || !uint(f[6])) return null;
        return new OpenStintMessage.Passing(Long.parseLong(f[1]), f[2], id(f[3]), Double.parseDouble(f[4]),
                Long.parseLong(f[5]), Long.parseLong(f[6]), Double.parseDouble(f[7]));
    }

    private static OpenStintMessage status(String[] f) {
        if (f.length < 7 || !ts(f[1]) || !decimal(f[2]) || !decimal(f[3]) || !uint(f[4]) || !uint(f[5])
                || !decimal(f[6])) return null;
        return new OpenStintMessage.Status(Long.parseLong(f[1]), Double.parseDouble(f[2]), Double.parseDouble(f[3]),
                Long.parseLong(f[4]), Long.parseLong(f[5]), Double.parseDouble(f[6]));
    }

    private static OpenStintMessage timeSync(String[] f) {
        if (f.length < 5 || !validType(f[2]) || !ts(f[1]) || !ID.matcher(f[3]).matches() || !uint(f[4])) return null;
        return new OpenStintMessage.TimeSync(Long.parseLong(f[1]), f[2], id(f[3]), Long.parseLong(f[4]));
    }

    private static OpenStintMessage learning(String[] f) {
        if (f.length < 3 || !ts(f[1])) return null;
        return switch (f[2]) {
            case "START", "INTERRUPTED", "DONE", "RESET" -> new OpenStintMessage.Learning(Long.parseLong(f[1]), f[2]);
            default -> null;
        };
    }

    private static boolean validType(String type) {
        return "OPN".equals(type) || "AMB".equals(type);
    }

    private static boolean ts(String s) {
        return TIMESTAMP.matcher(s).matches();
    }

    private static boolean uint(String s) {
        return UINT.matcher(s).matches();
    }

    private static boolean decimal(String s) {
        return DECIMAL.matcher(s).matches();
    }

    /** A transponder id is a non-negative number of any width; it stays text, without leading zeros. */
    private static String id(String digits) {
        int i = 0;
        while (i < digits.length() - 1 && digits.charAt(i) == '0') i++;
        return digits.substring(i);
    }
}
