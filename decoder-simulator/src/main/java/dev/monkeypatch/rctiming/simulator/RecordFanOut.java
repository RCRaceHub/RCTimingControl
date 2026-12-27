package dev.monkeypatch.rctiming.simulator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketAddress;
import java.util.HexFormat;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Re-serves the records the {@link DecoderRecorder} reads to any number of other programs (RCTimingControl, RCResults),
 * so the decoder itself sees one connection however many programs want its data.
 *
 * <p>It listens on a TCP port. Each client that connects gets every record from then on, as the decoder sent it
 * (RC-4 text has no handshake or history to replay). {@link #send} is called on the recorder's reading thread and never
 * blocks on a client: each client has its own writer thread and a bounded queue, and a client that falls too far
 * behind or whose socket fails is dropped, without affecting the recording or the other clients.
 *
 * <p>Nothing a client sends is answered or passed to the decoder, but it is logged (printable text and hex, up to
 * {@value #LOG_LIMIT} bytes a client), to show what a third-party timing program expects of a decoder. Each client has a
 * reader thread for this. A client that stops sending, even by closing its side of the connection, still gets records;
 * it is only dropped when a write to it fails.
 */
final class RecordFanOut implements Closeable {

    private static final Logger log = LoggerFactory.getLogger(RecordFanOut.class);
    private static final int QUEUE_LIMIT = 1_000;
    static final int LOG_LIMIT = 4_096;

    private final ServerSocket server;
    private final CopyOnWriteArrayList<Client> clients = new CopyOnWriteArrayList<>();

    /** Starts listening on {@code port} ({@code 0} picks a free one, see {@link #port()}). */
    RecordFanOut(int port) throws IOException {
        server = new ServerSocket(port);
        Thread acceptor = new Thread(this::acceptLoop, "record-fanout-accept");
        acceptor.setDaemon(true);
        acceptor.start();
        log.info("[RECORDER] Re-serving records on port {}", server.getLocalPort());
    }

    int port() {
        return server.getLocalPort();
    }

    int clientCount() {
        return clients.size();
    }

    /** Hands one record (with its SOH and CRLF) to every connected client; never blocks. */
    void send(byte[] record) {
        for (Client client : clients) {
            if (!client.queue.offer(record)) {
                log.warn("[RECORDER] Dropping slow client {}", client.socket.getRemoteSocketAddress());
                client.close();
            }
        }
    }

    @Override
    public void close() {
        try {
            server.close();
        } catch (IOException ignored) {
            // shutting down
        }
        clients.forEach(Client::close);
    }

    private void acceptLoop() {
        while (!server.isClosed()) {
            try {
                Socket socket = server.accept();
                Client client = new Client(socket);
                clients.add(client);
                log.info("[RECORDER] Client connected: {}", socket.getRemoteSocketAddress());
                Thread writer = new Thread(client::writeLoop, "record-fanout-writer");
                writer.setDaemon(true);
                writer.start();
                Thread reader = new Thread(client::readLoop, "record-fanout-reader");
                reader.setDaemon(true);
                reader.start();
            } catch (IOException e) {
                if (!server.isClosed()) {
                    log.warn("[RECORDER] Accept failed: {}", e.getMessage());
                }
            }
        }
    }

    /** The bytes as ASCII, with anything unprintable escaped so a client cannot forge or garble log lines. */
    static String printable(byte[] bytes, int length) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < length; i++) {
            int b = bytes[i] & 0xff;
            switch (b) {
                case '\t' -> text.append("\\t");
                case '\r' -> text.append("\\r");
                case '\n' -> text.append("\\n");
                case '\\', '"' -> text.append('\\').append((char) b);
                default -> {
                    if (b >= 0x20 && b < 0x7f) {
                        text.append((char) b);
                    } else {
                        text.append(String.format("\\x%02x", b));
                    }
                }
            }
        }
        return text.toString();
    }

    private final class Client {
        final Socket socket;
        final BlockingQueue<byte[]> queue = new LinkedBlockingQueue<>(QUEUE_LIMIT);
        private volatile boolean closed;

        Client(Socket socket) {
            this.socket = socket;
        }

        void writeLoop() {
            try {
                OutputStream out = socket.getOutputStream();
                while (!closed) {
                    byte[] record = queue.take();
                    out.write(record);
                    out.flush();
                }
            } catch (IOException e) {
                log.info("[RECORDER] Client {} gone: {}", socket.getRemoteSocketAddress(), e.getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                close();
            }
        }

        /** Logs what the client sends, and keeps reading past the log limit so the client's writes never stall. */
        void readLoop() {
            SocketAddress address = socket.getRemoteSocketAddress();
            try {
                InputStream in = socket.getInputStream();
                byte[] buffer = new byte[256];
                int logged = 0;
                int read;
                while ((read = in.read(buffer)) != -1) {
                    int length = Math.min(read, LOG_LIMIT - logged);
                    if (length > 0) {
                        log.info("[RECORDER] Client {} sent {} bytes: \"{}\" (hex {})", address, length,
                                printable(buffer, length), HexFormat.ofDelimiter(" ").formatHex(buffer, 0, length));
                        logged += length;
                        if (logged == LOG_LIMIT) {
                            log.info("[RECORDER] Not logging any more from client {}", address);
                        }
                    }
                }
                log.info("[RECORDER] Client {} closed its sending side", address);
            } catch (IOException e) {
                if (!closed) {
                    log.info("[RECORDER] Reading from client {} failed: {}", address, e.getMessage());
                }
            }
        }

        void close() {
            closed = true;
            clients.remove(this);
            queue.offer(new byte[0]);
            try {
                socket.close();
            } catch (IOException ignored) {
                // already gone
            }
        }
    }
}
