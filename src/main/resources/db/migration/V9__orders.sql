CREATE TABLE orders (
  id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  tenant_id        UUID          NOT NULL REFERENCES tenants(id),
  customer_id      BIGINT        NOT NULL,
  customer_subject UUID          NOT NULL,                       -- Keycloak user id, for live updates
  customer_email   VARCHAR(254)  NOT NULL,                       -- as it was when the order was placed
  idempotency_key  VARCHAR(100)  NOT NULL,
  status           VARCHAR(20)   NOT NULL CONSTRAINT ck_orders_status CHECK (status IN
    ('PENDING_PAYMENT','PAID','SHIPPED','DELIVERED','CANCELLED','EXPIRED','REFUNDED')),
  payment_method   VARCHAR(20),                                  -- set once the order is confirmed
  total            NUMERIC(12,2) NOT NULL CONSTRAINT ck_orders_total CHECK (total >= 0),
  currency         CHAR(3)       NOT NULL,
  ship_full_name   VARCHAR(120)  NOT NULL,
  ship_phone       VARCHAR(20)   NOT NULL,
  ship_line1       VARCHAR(200)  NOT NULL,
  ship_line2       VARCHAR(200),
  ship_city        VARCHAR(80)   NOT NULL,
  ship_state       VARCHAR(80)   NOT NULL,
  ship_pincode     VARCHAR(10)   NOT NULL,
  version          BIGINT        NOT NULL DEFAULT 0,
  created_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
  updated_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
  CONSTRAINT uk_orders_customer_idem UNIQUE (tenant_id, customer_id, idempotency_key),
  CONSTRAINT uk_orders_tenant_id     UNIQUE (tenant_id, id),
  CONSTRAINT fk_orders_customer FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id)
);
CREATE INDEX idx_orders_customer_created ON orders (tenant_id, customer_id, created_at DESC, id DESC);
CREATE INDEX idx_orders_created          ON orders (tenant_id, created_at DESC, id DESC);
CREATE INDEX idx_orders_status_created   ON orders (tenant_id, status, created_at DESC, id DESC);

CREATE TABLE order_lines (
  id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  tenant_id     UUID          NOT NULL REFERENCES tenants(id),
  order_id      BIGINT        NOT NULL,
  variant_id    BIGINT        NOT NULL,
  product_name  VARCHAR(200)  NOT NULL,                          -- snapshots: later edits do not change history
  variant_label VARCHAR(200)  NOT NULL,
  unit_price    NUMERIC(12,2) NOT NULL CONSTRAINT ck_order_lines_price CHECK (unit_price > 0),
  quantity      INT           NOT NULL CONSTRAINT ck_order_lines_quantity CHECK (quantity > 0),
  version       BIGINT        NOT NULL DEFAULT 0,
  created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
  updated_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
  CONSTRAINT uk_order_lines_order_variant UNIQUE (tenant_id, order_id, variant_id),
  CONSTRAINT fk_order_lines_order FOREIGN KEY (tenant_id, order_id)
    REFERENCES orders (tenant_id, id) ON DELETE CASCADE,
  CONSTRAINT fk_order_lines_variant FOREIGN KEY (tenant_id, variant_id) REFERENCES product_variants (tenant_id, id)
);
CREATE INDEX idx_order_lines_variant ON order_lines (tenant_id, variant_id);

-- Stock can only be held for an order that exists in the same shop.
ALTER TABLE stock_reservations ADD CONSTRAINT fk_reservations_order
  FOREIGN KEY (tenant_id, order_id) REFERENCES orders (tenant_id, id);

ALTER TABLE orders ENABLE ROW LEVEL SECURITY;
ALTER TABLE orders FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON orders
  USING (tenant_id = current_setting('app.tenant_id')::uuid)
  WITH CHECK (tenant_id = current_setting('app.tenant_id')::uuid);

ALTER TABLE order_lines ENABLE ROW LEVEL SECURITY;
ALTER TABLE order_lines FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON order_lines
  USING (tenant_id = current_setting('app.tenant_id')::uuid)
  WITH CHECK (tenant_id = current_setting('app.tenant_id')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE ON orders, order_lines TO shop_app, shop_platform;
