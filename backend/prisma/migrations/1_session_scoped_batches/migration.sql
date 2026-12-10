BEGIN;
CREATE UNIQUE INDEX "action_events_session_id_event_id_key" ON "action_events" ("session_id", "event_id");
DROP INDEX "action_events_event_id_key";
CREATE UNIQUE INDEX "upload_batches_session_id_batch_index_key" ON "upload_batches" ("session_id", "batch_index");
COMMIT;
