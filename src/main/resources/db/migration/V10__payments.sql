-- One row per payment attempt, written before the gateway is called so every webhook can be matched.
CREATE TABLE payments (
  id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  tenant_id          UUID         NOT NULL REFERENCES tenants(id),
  order_id           BIGINT       NOT NULL,
  method             VARCHAR(20)  NOT NULL CONSTRAINT ck_payments_method CHECK (method IN ('COD','RAZORPAY')),
  gateway_ref        VARCHAR(100),                               -- null until the gateway has answered
  gateway_payment_id VARCHAR(100),
  expected_minor     BIGINT       NOT NULL CONSTRAINT ck_payments_expected CHECK (expected_minor >= 0),
  captured_minor     BIGINT,
  captured_currency  VARCHAR(10),
  currency           CHAR(3)      NOT NULL,
  status             VARCHAR(20)  NOT NULL CONSTRAINT ck_payments_status CHECK (status IN
    ('PENDING','CAPTURED','FAILED','MISMATCH','REFUND_PENDING','REFUNDED')),
  version            BIGINT       NOT NULL DEFAULT 0,
  created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT uk_payments_tenant_id   UNIQUE (tenant_id, id),
  CONSTRAINT uk_payments_gateway_ref UNIQUE (tenant_id, method, gateway_ref),
  CONSTRAINT fk_payments_order FOREIGN KEY (tenant_id, order_id) REFERENCES orders (tenant_id, id)
);
CREATE INDEX idx_payments_order ON payments (tenant_id, order_id);
-- A double click cannot open two attempts with the same method.
CREATE UNIQUE INDEX uk_payments_open_attempt ON payments (tenant_id, order_id, method) WHERE status = 'PENDING';
-- The reconciliation and refund jobs only scan unfinished rows.
CREATE INDEX idx_payments_unfinished ON payments (tenant_id, status, created_at)
  WHERE status IN ('PENDING','REFUND_PENDING');

CREATE TABLE processed_webhooks (
  tenant_id    UUID         NOT NULL REFERENCES tenants(id),
  method       VARCHAR(20)  NOT NULL,
  event_id     VARCHAR(150) NOT NULL,
  processed_at TIMESTAMPTZ  NOT NULL,
  PRIMARY KEY (tenant_id, method, event_id)
);

ALTER TABLE payments ENABLE ROW LEVEL SECURITY;
ALTER TABLE payments FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON payments
  USING (tenant_id = current_setting('app.tenant_id')::uuid)
  WITH CHECK (tenant_id = current_setting('app.tenant_id')::uuid);

ALTER TABLE processed_webhooks ENABLE ROW LEVEL SECURITY;
ALTER TABLE processed_webhooks FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON processed_webhooks
  USING (tenant_id = current_setting('app.tenant_id')::uuid)
  WITH CHECK (tenant_id = current_setting('app.tenant_id')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE ON payments, processed_webhooks TO shop_app, shop_platform;
