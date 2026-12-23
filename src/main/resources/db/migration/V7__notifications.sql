CREATE TABLE notifications (
  id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  tenant_id   UUID         NOT NULL REFERENCES tenants(id),
  customer_id BIGINT       NOT NULL,
  source_key  VARCHAR(100) NOT NULL,             -- what it is about, e.g. order:88:SHIPPED
  title       VARCHAR(200) NOT NULL,
  link        VARCHAR(300),
  read_at     TIMESTAMPTZ,
  version     BIGINT       NOT NULL DEFAULT 0,
  created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT uk_notifications_tenant_id UNIQUE (tenant_id, id),
  -- Nobody is told the same thing twice, even if an event arrives again under a new id.
  CONSTRAINT uk_notifications_source UNIQUE (tenant_id, customer_id, source_key),
  CONSTRAINT fk_notifications_customer FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id)
);
CREATE INDEX idx_notifications_customer ON notifications (tenant_id, customer_id, id DESC);

-- Who placed an order, learned from order events: payment events name only the order.
CREATE TABLE notification_order_owners (
  tenant_id        UUID        NOT NULL REFERENCES tenants(id),
  order_id         BIGINT      NOT NULL,
  customer_id      BIGINT      NOT NULL,
  customer_subject VARCHAR(64) NOT NULL,         -- Keycloak user id, names the live channel
  PRIMARY KEY (tenant_id, order_id),
  CONSTRAINT fk_notification_owner_customer FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id)
);
CREATE INDEX idx_notification_owner_customer ON notification_order_owners (tenant_id, customer_id);

DO $$
DECLARE t TEXT;
BEGIN
  FOREACH t IN ARRAY ARRAY['notifications', 'notification_order_owners'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format('CREATE POLICY tenant_isolation ON %I
                      USING (tenant_id = current_setting(''app.tenant_id'')::uuid)
                      WITH CHECK (tenant_id = current_setting(''app.tenant_id'')::uuid)', t);
  END LOOP;
END
$$;

GRANT SELECT, INSERT, UPDATE ON notifications, notification_order_owners TO shop_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON notifications, notification_order_owners TO shop_platform;
