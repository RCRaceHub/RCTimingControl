package dev.monkeypatch.rctiming.simulator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Simple TCP server that emits RC-4 text frames to connected clients.
 *
 * <p><strong>[SIMULATOR] DEV-ONLY — do not run on production hosts</strong>
 *
 * <p>Supports these operating modes:
 * <ul>
 *   <li>{@link #playback(int, String, double)} — replays a {@code .dump} file at configurable speed</li>
 *   <li>{@link #generative(int, List, long, long)} — emits synthetic PASSING records for a list of transponders</li>
 *   <li>{@link #trackLoop(int, TrackSimulation, int, long)} — one loop of a track shared with other servers, so a finish
 *       decoder and split decoders see the same cars (#678)</li>
 * </ul>
 *
 * <p>Each accepted TCP connection is handled on a separate daemon thread.
 * Start via {@link #start()} and stop via {@link #stop()}.
 *
 * <p>There is no handshake or request: like a real RC-4 decoder (port 5100 by default), it starts sending as soon as
 * a client connects. The server never reads from clients. Use it only for development, demos and tests, never
 * against a real race.
 */
public class FakeDecoderServer implements SimulatedDecoder {

    private static final Logger log = LoggerFactory.getLogger(FakeDecoderServer.class);

    /** What the server sends one connected client, until the client goes or the thread is interrupted. */
    @FunctionalInterface
    interface ClientSession {
        /** Writes records to the client until done; closing the client's socket makes the write fail and ends it. */
        void serve(OutputStream out) throws IOException;
    }

    private final int           port;
    private final String        mode;
    private final ClientSession session;

    private ServerSocket     serverSocket;
    private ExecutorService  acceptorThread;
    private final AtomicBoolean running = new AtomicBoolean(false);

    // Track active client sockets so we can close them on stop()
    private final CopyOnWriteArrayList<Socket> activeClients = new CopyOnWriteArrayList<>();

    // Private constructor — use factory methods
    private FakeDecoderServer(int port, String mode, ClientSession session) {
        this.port    = port;
        this.mode    = mode;
        this.session = session;
    }

    /** Create a playback-mode server that replays a {@code .dump} file. */
    public static FakeDecoderServer playback(int port, String dumpFilePath, double speed) {
        return new FakeDecoderServer(port, "PLAYBACK", out -> PlaybackMode.replay(out, dumpFilePath, speed));
    }

    /** Create a generative-mode server emitting synthetic PASSING records with lap-time variation. */
    public static FakeDecoderServer generative(int port, List<String> transponders,
                                               long intervalMs, long jitterMs) {
        return new FakeDecoderServer(port, "GENERATIVE",
                out -> GenerativeMode.run(out, transponders, intervalMs, jitterMs));
    }

    /** Create a server whose cars behave like a real track's: see {@link RealisticMode}. */
    public static FakeDecoderServer realistic(int port, List<String> transponders, long intervalMs, long seed) {
        return new FakeDecoderServer(port, "REALISTIC",
                out -> RealisticMode.run(out, transponders, intervalMs, seed));
    }

    /** Create a server that sends the cars of the heat RCTC says is on the track: see {@link FollowMode}. */
    public static FakeDecoderServer follow(int port, String rctcUrl, String token, long intervalMs, long seed,
                                           double jumpStartShare) {
        RctcHeatSource source = new RctcHeatSource(rctcUrl, token);
        return new FakeDecoderServer(port, "FOLLOW", out -> FollowMode.run(out, source, intervalMs, seed, jumpStartShare));
    }

    /**
     * Create a server for one loop of a shared {@link TrackSimulation}: the start/finish loop (0) or a split (1 up).
     *
     * @param delayMs how long each record is held back, ms; see {@link TrackMode}
     */
    public static FakeDecoderServer trackLoop(int port, TrackSimulation track, int loop, long delayMs) {
        return new FakeDecoderServer(port, loop == 0 ? "TRACK finish loop" : "TRACK split " + loop,
                out -> TrackMode.run(out, track, loop, delayMs));
    }

    /**
     * Start listening on the configured port.
     *
     * @throws IOException if the port cannot be bound
     */
    @Override
    public void start() throws IOException {
        log.info("[SIMULATOR] DEV-ONLY — do not run on production hosts");
        log.info("[SIMULATOR] Starting FakeDecoderServer on port {} ({})", port, mode);
        serverSocket   = new ServerSocket(port);
        running.set(true);
        acceptorThread = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "fake-decoder-acceptor-" + port);
            t.setDaemon(true);
            return t;
        });
        acceptorThread.submit(this::acceptLoop);
    }

    /** Stop the server and close all resources. Idempotent. */
    @Override
    public void stop() {
        running.set(false);
        // Close all active client sockets so their serving threads exit promptly
        for (Socket client : activeClients) {
            try { client.close(); } catch (IOException ignored) {}
        }
        activeClients.clear();
        if (serverSocket != null && !serverSocket.isClosed()) {
            try { serverSocket.close(); } catch (IOException ignored) {}
        }
        if (acceptorThread != null) {
            acceptorThread.shutdownNow();
        }
        log.info("[SIMULATOR] FakeDecoderServer stopped (port {})", port);
    }

    private void acceptLoop() {
        while (running.get()) {
            try {
                Socket client = serverSocket.accept();
                log.info("[SIMULATOR] Client connected: {}", client.getRemoteSocketAddress());
                activeClients.add(client);
                Thread clientThread = new Thread(() -> serveClient(client),
                                                 "fake-decoder-client-" + port);
                clientThread.setDaemon(true);
                clientThread.start();
            } catch (IOException e) {
                if (running.get()) {
                    log.warn("[SIMULATOR] Accept error: {}", e.getMessage());
                }
            }
        }
    }

    private void serveClient(Socket client) {
        try (OutputStream out = client.getOutputStream()) {
            session.serve(out);
        } catch (IOException e) {
            if (running.get()) {
                log.warn("[SIMULATOR] Client disconnected: {}", e.getMessage());
            }
        } finally {
            activeClients.remove(client);
            try { client.close(); } catch (IOException ignored) {}
        }
    }
}
