-- An export queued by an official's Re-upload is forced: if RaceHub says it already holds a revision at or above it
-- (as after a reinstall, when RCTC counts from 1 again), the sender queues the event again above RaceHub's
-- revision. An automatic export is never forced, so it never overwrites what RaceHub holds on its own.
ALTER TABLE results_outbox ADD COLUMN forced BOOLEAN NOT NULL DEFAULT 0 CHECK (forced IN (0, 1));
