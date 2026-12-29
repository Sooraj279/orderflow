CREATE TABLE IF NOT EXISTS orders (
    id uuid PRIMARY KEY,
    product text NOT NULL,
    quantity int NOT NULL CHECK (quantity BETWEEN 1 AND 20),
    cents int NOT NULL CHECK (cents > 0),
    status text NOT NULL CHECK (status IN ('PLACED','CANCELLED')),
    version int NOT NULL
);
CREATE TABLE IF NOT EXISTS outbox (
    seq bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    event_id uuid UNIQUE NOT NULL,
    order_id uuid NOT NULL REFERENCES orders(id),
    payload text NOT NULL,
    stream_id text
);
CREATE INDEX IF NOT EXISTS waiting ON outbox(seq) WHERE stream_id IS NULL;
