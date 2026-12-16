package dev.monkeypatch.rctiming.simulator;

import java.io.IOException;

/** A fake decoder the simulator can run: the RC-4 TCP server or the OpenStint ZeroMQ publisher. */
interface SimulatedDecoder {

    /**
     * Starts listening or publishing.
     *
     * @throws IOException if the port cannot be bound
     */
    void start() throws IOException;

    /** Stops and releases everything. Idempotent. */
    void stop();
}
