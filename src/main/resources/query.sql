CREATE TABLE IF NOT EXISTS projection (
    id uuid PRIMARY KEY, version int NOT NULL, payload text NOT NULL,
    changed bigint NOT NULL, lag_ms bigint NOT NULL
);
CREATE TABLE IF NOT EXISTS received (event_id uuid PRIMARY KEY);
CREATE TABLE IF NOT EXISTS checkpoint (
    singleton boolean PRIMARY KEY CHECK (singleton),
    position text NOT NULL DEFAULT '0-0',
    duplicates bigint NOT NULL DEFAULT 0,
    paused boolean NOT NULL DEFAULT false
);
INSERT INTO checkpoint(singleton) VALUES(true) ON CONFLICT DO NOTHING;
