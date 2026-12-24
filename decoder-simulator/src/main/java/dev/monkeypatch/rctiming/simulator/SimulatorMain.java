package dev.monkeypatch.rctiming.simulator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Entry point for the standalone AMB RC-4 TCP decoder simulator.
 *
 * <h3>Usage</h3>
 * <pre>
 * ./gradlew :decoder-simulator:runSimulator --args="--mode=playback --port=5100 --speed=1.0"
 * ./gradlew :decoder-simulator:runSimulator --args="--mode=generative --port=5100 --transponders=11111,22222,33333 --interval-ms=12500 --jitter-ms=2500"
 * </pre>
 *
 * <h3>Flags</h3>
 * <ul>
 *   <li>{@code --mode} — {@code playback}, {@code generative}, {@code realistic}, {@code follow} or {@code track} (required)</li>
 *   <li>{@code --protocol} — {@code rc4} (the default) or {@code openstint}, a ZeroMQ publisher like the OpenStint
 *       decoder (generative and track modes only; default port 5556)</li>
 *   <li>{@code --rctc}, {@code --token} — {@code follow} mode: RCTC's address and a read-scope API token (or set
 *       {@code RCTC_TOKEN})</li>
 *   <li>{@code --jump-start-chance} — {@code follow} mode: share of cars that go early at each start, 0 to 1
 *       (default 0.03)</li>
 *   <li>{@code --seed} — {@code realistic} mode: seed for a repeatable run (default: random)</li>
 *   <li>{@code --port} — TCP port to listen on (default: 5100, or 5556 for openstint)</li>
 *   <li>{@code --speed} — playback speed factor (default: 1.0; playback mode only)</li>
 *   <li>{@code --file} — the {@code .dump} file to replay (default: the bundled sample; playback mode only)</li>
 *   <li>{@code --transponders} — comma-separated transponder IDs (default: 11111,22222; generative mode only)</li>
 *   <li>{@code --interval-ms} — base lap time in milliseconds (default: 12500; generative mode only)</li>
 *   <li>{@code --jitter-ms} — spread of the per-lap noise, with per-driver pace and occasional slow laps on top (default: 2500; generative only)</li>
 *   <li>{@code --split-ports} — {@code track} mode: comma-separated ports, one fake split decoder each, in track order;
 *       {@code --port} is the start/finish decoder (default: none)</li>
 *   <li>{@code --split-positions} — {@code track} mode: where each split is, as a share of the lap after the finish
 *       loop, such as {@code 0.35,0.7} (default: spread evenly)</li>
 *   <li>{@code --split-delay-ms} — {@code track} mode: how long each split decoder holds its records back, to fake a
 *       clock offset against the finish decoder, such as {@code 0,25}, never negative (default: 0 each; the finish
 *       decoder is never
 *       delayed)</li>
 * </ul>
 *
 * <p>Invalid or missing required arguments cause usage to be printed to stderr and exit code 2.
 */
public class SimulatorMain {

    private static final Logger log = LoggerFactory.getLogger(SimulatorMain.class);

    /**
     * Parses the flags, starts the chosen mode and blocks until the process is stopped; a shutdown hook stops the
     * server. Bad flags print usage and exit with status 2.
     */
    public static void main(String[] args) throws IOException, InterruptedException {
        Map<String, String> flags = parseFlags(args);

        String mode = flags.get("--mode");
        if (mode == null) {
            printUsageAndExit("--mode is required");
        }

        int    port       = parseFlag(flags, "--port",        5100,    Integer::parseInt,   "an integer");
        double speed      = parseFlag(flags, "--speed",       1.0,     Double::parseDouble, "a number");
        long   intervalMs = parseFlag(flags, "--interval-ms", 12_500L, Long::parseLong,     "a long integer");
        long   jitterMs   = parseFlag(flags, "--jitter-ms",   2_500L,  Long::parseLong,     "a long integer");

        if (intervalMs <= 0) {
            printUsageAndExit("--interval-ms must be above zero");
        }

        List<String> transponders = new ArrayList<>();
        String txpRaw = flags.getOrDefault("--transponders", "11111,22222");
        for (String t : txpRaw.split(",")) {
            String trimmed = t.trim();
            if (!trimmed.isEmpty()) transponders.add(trimmed);
        }

        String protocol = flags.getOrDefault("--protocol", "rc4");
        if (!protocol.equals("rc4") && !protocol.equals("openstint")) {
            printUsageAndExit("--protocol must be rc4 or openstint");
        }
        boolean openStint = protocol.equals("openstint");
        // The OpenStint decoder listens on 5556 unless told otherwise
        if (openStint && !flags.containsKey("--port")) port = 5556;

        List<SimulatedDecoder> servers = new ArrayList<>();
        switch (mode) {
            case "playback" -> {
                if (openStint) printUsageAndExit("--mode=playback replays RC-4 dumps; use generative or track with openstint");
                servers.add(FakeDecoderServer.playback(port, flags.get("--file"), speed));
            }
            case "generative" -> servers.add(openStint
                    ? OpenStintPublisher.generative(port, transponders, intervalMs, jitterMs)
                    : FakeDecoderServer.generative(port, transponders, intervalMs, jitterMs));
            case "realistic" -> {
                if (openStint) printUsageAndExit("--mode=realistic sends RC-4 text only");
                servers.add(FakeDecoderServer.realistic(port, transponders, intervalMs,
                        parseFlag(flags, "--seed", System.nanoTime(), Long::parseLong, "a long integer")));
            }
            case "follow" -> {
                if (openStint) printUsageAndExit("--mode=follow sends RC-4 text only");
                String token = flags.getOrDefault("--token", System.getenv("RCTC_TOKEN"));
                if (!flags.containsKey("--rctc") || token == null || token.isBlank()) {
                    printUsageAndExit("--mode=follow needs --rctc=<address> and a token in --token or RCTC_TOKEN");
                }
                try {
                    java.net.URI uri = java.net.URI.create(flags.get("--rctc"));
                    if (uri.getHost() == null || !uri.getScheme().startsWith("http")) {
                        throw new IllegalArgumentException("no host");
                    }
                    if (!java.util.Set.of("localhost", "127.0.0.1", "::1", "[::1]").contains(uri.getHost())
                            && uri.getScheme().equals("http")) {
                        log.warn("[SIMULATOR] The token goes to {} over plain http; use it on a trusted network only",
                                uri.getHost());
                    }
                } catch (IllegalArgumentException | NullPointerException e) {
                    printUsageAndExit("--rctc must be an address such as http://localhost:8080");
                }
                double jumpChance = parseFlag(flags, "--jump-start-chance", HeatTracker.JUMP_START_SHARE,
                        Double::parseDouble, "a number from 0 to 1");
                if (!(jumpChance >= 0 && jumpChance <= 1)) {
                    printUsageAndExit("--jump-start-chance must be from 0 to 1");
                }
                servers.add(FakeDecoderServer.follow(port, flags.get("--rctc"), token, intervalMs,
                        parseFlag(flags, "--seed", System.nanoTime(), Long::parseLong, "a long integer"),
                        jumpChance));
            }
            case "track"      -> servers.addAll(trackServers(flags, port, transponders, intervalMs, jitterMs, openStint));
            default -> { printUsageAndExit("Unknown --mode: " + mode); return; }
        }

        for (SimulatedDecoder server : servers) {
            server.start();
        }

        Runtime.getRuntime().addShutdownHook(new Thread(() -> servers.forEach(SimulatedDecoder::stop)));
        log.info("[SIMULATOR] Running — Ctrl-C to stop");
        Thread.currentThread().join(); // block forever
    }

    /**
     * The servers for {@code track} mode: the finish decoder on {@code port} and one per {@code --split-ports} entry.
     * Exits with usage if the lists disagree in length or a position is not strictly between 0 and 1 and rising.
     */
    private static List<SimulatedDecoder> trackServers(Map<String, String> flags, int port,
                                                       List<String> transponders, long intervalMs, long jitterMs,
                                                       boolean openStint) {
        int[] ports = parseList(flags.get("--split-ports"), Integer::parseInt).stream().mapToInt(i -> i).toArray();
        double[] positions;
        if (flags.containsKey("--split-positions")) {
            positions = parseList(flags.get("--split-positions"), Double::parseDouble)
                    .stream().mapToDouble(d -> d).toArray();
        } else {
            positions = new double[ports.length];
            for (int i = 0; i < ports.length; i++) {
                positions[i] = (i + 1) / (double) (ports.length + 1);
            }
        }
        List<Long> delays = flags.containsKey("--split-delay-ms")
                ? parseList(flags.get("--split-delay-ms"), Long::parseLong)
                : Collections.nCopies(ports.length, 0L);
        if (positions.length != ports.length || delays.size() != ports.length) {
            printUsageAndExit("--split-ports, --split-positions and --split-delay-ms need the same number of entries");
        }
        if (delays.stream().anyMatch(d -> d < 0)) {
            printUsageAndExit("--split-delay-ms must not be negative");
        }
        if (Arrays.stream(ports).anyMatch(p -> p == port)
                || Arrays.stream(ports).distinct().count() != ports.length) {
            printUsageAndExit("--port and --split-ports must all be different");
        }
        for (int i = 0; i < positions.length; i++) {
            if (!(positions[i] > 0 && positions[i] < 1) || (i > 0 && positions[i] <= positions[i - 1])) {
                printUsageAndExit("--split-positions must rise and stay between 0 and 1");
            }
        }
        TrackSimulation track = new TrackSimulation(transponders, intervalMs, jitterMs, positions,
                System.currentTimeMillis(), System.nanoTime());
        List<SimulatedDecoder> servers = new ArrayList<>();
        servers.add(openStint ? OpenStintPublisher.trackLoop(port, track, 0, 0)
                : FakeDecoderServer.trackLoop(port, track, 0, 0));
        for (int i = 0; i < ports.length; i++) {
            servers.add(openStint ? OpenStintPublisher.trackLoop(ports[i], track, i + 1, delays.get(i))
                    : FakeDecoderServer.trackLoop(ports[i], track, i + 1, delays.get(i)));
        }
        return servers;
    }

    /** A comma-separated list read with {@code parse}; empty when absent. Exits with usage if an entry is unreadable. */
    private static <T> List<T> parseList(String raw, Function<String, T> parse) {
        List<T> values = new ArrayList<>();
        if (raw == null) {
            return values;
        }
        for (String part : raw.split(",")) {
            if (part.isBlank()) {
                continue;
            }
            try {
                values.add(parse.apply(part.trim()));
            } catch (NumberFormatException e) {
                printUsageAndExit("Not a number: " + part);
            }
        }
        return values;
    }

    private static Map<String, String> parseFlags(String[] args) {
        java.util.HashMap<String, String> map = new java.util.HashMap<>();
        for (String arg : args) {
            if (!arg.startsWith("--")) {
                System.err.println("Unknown argument: " + arg);
                printUsageAndExit(null);
            }
            int eq = arg.indexOf('=');
            if (eq < 0) {
                map.put(arg, "true");
            } else {
                map.put(arg.substring(0, eq), arg.substring(eq + 1));
            }
        }
        return map;
    }

    /** The flag's value read by {@code parse}, or {@code def} when it isn't given; exits with usage if unreadable. */
    private static <T> T parseFlag(Map<String, String> flags, String key, T def, Function<String, T> parse,
                                   String what) {
        try { return flags.containsKey(key) ? parse.apply(flags.get(key)) : def; }
        catch (NumberFormatException e) { printUsageAndExit(key + " must be " + what); return def; }
    }

    private static void printUsageAndExit(String error) {
        if (error != null) System.err.println("Error: " + error);
        System.err.println("""
            Usage:
              --mode=playback|generative|realistic|follow|track  (required)
              --protocol=rc4|openstint    Decoder to imitate (default: rc4; openstint has no playback mode)
              --port=5100                 TCP port (default: 5100; 5556 for openstint)
              --speed=1.0                 Playback speed factor (playback only)
              --file=/path/to/dump        Dump file path (playback only; default: classpath sample)
              --transponders=11111,22222  Transponder IDs (generative only)
              --jump-start-chance=0.03    Follow mode: share of cars that go early at each start (default: 0.03)
              --seed=42                   Realistic and follow modes: repeat a run (default: random)
              --rctc=http://host:8080     Follow mode: RCTC's address
              --token=rct_...             Follow mode: read-scope API token (or set RCTC_TOKEN)
              --interval-ms=12500         Base lap time in ms (default: 12500)
              --jitter-ms=2500            Lap-time noise spread ms (default: 2500)
              --split-ports=5101,5102     Track mode: one fake split decoder per port; --port is the finish decoder
              --split-positions=0.35,0.7  Track mode: each split's share of the lap (default: evenly spread)
              --split-delay-ms=0,25       Track mode: hold each split decoder's records back, to fake a clock offset
            """);
        System.exit(2);
    }
}
