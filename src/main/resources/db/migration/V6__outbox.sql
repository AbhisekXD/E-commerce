-- Events are written here in the business transaction and published to Kafka afterwards.
-- shop_app may only insert, and only for its own tenant. The relay runs as shop_platform.
CREATE TABLE outbox_events (
  id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  tenant_id    UUID         NOT NULL REFERENCES tenants(id),
  event_id     UUID         NOT NULL DEFAULT gen_random_uuid(),
  topic        VARCHAR(100) NOT NULL,
  aggregate_id VARCHAR(64)  NOT NULL,
  event_type   VARCHAR(80)  NOT NULL,
  payload      JSONB        NOT NULL,
  trace_id     VARCHAR(64),
  created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
  attempts     INT          NOT NULL DEFAULT 0,
  next_try_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  published_at TIMESTAMPTZ,
  last_error   VARCHAR(500),
  CONSTRAINT uk_outbox_event_id UNIQUE (event_id)
);
-- Partial indexes stay small: they hold only what is still waiting, or only what can be purged.
CREATE INDEX idx_outbox_pending ON outbox_events (id) WHERE published_at IS NULL;
CREATE INDEX idx_outbox_pending_key ON outbox_events (tenant_id, topic, aggregate_id, id) WHERE published_at IS NULL;
CREATE INDEX idx_outbox_published ON outbox_events (published_at) WHERE published_at IS NOT NULL;

-- One row per event a consumer group has handled, written in the transaction of the handling itself.
CREATE TABLE processed_events (
  tenant_id      UUID        NOT NULL REFERENCES tenants(id),
  consumer_group VARCHAR(60) NOT NULL,
  event_id       UUID        NOT NULL,
  processed_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (tenant_id, consumer_group, event_id)
);
CREATE INDEX idx_processed_events_age ON processed_events (processed_at);

DO $$
DECLARE t TEXT;
BEGIN
  FOREACH t IN ARRAY ARRAY['outbox_events', 'processed_events'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format('CREATE POLICY tenant_isolation ON %I
                      USING (tenant_id = current_setting(''app.tenant_id'')::uuid)
                      WITH CHECK (tenant_id = current_setting(''app.tenant_id'')::uuid)', t);
  END LOOP;
END
$$;

GRANT INSERT ON outbox_events TO shop_app;
GRANT SELECT, INSERT ON processed_events TO shop_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON outbox_events, processed_events TO shop_platform;

-- Which pod runs a scheduled job. Holds no shop data, so there is no tenant and no RLS.
CREATE TABLE shedlock (
  name       VARCHAR(64)  PRIMARY KEY,
  lock_until TIMESTAMPTZ  NOT NULL,
  locked_at  TIMESTAMPTZ  NOT NULL,
  locked_by  VARCHAR(255) NOT NULL
);
GRANT SELECT, INSERT, UPDATE ON shedlock TO shop_app, shop_platform;
