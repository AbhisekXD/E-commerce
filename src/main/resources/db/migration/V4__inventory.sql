-- Stock per variant. PostgreSQL is the ledger; the Redis gate in front of it is only a filter.

-- Target for the inventory key below, so a stock row can never name the wrong product.
ALTER TABLE product_variants ADD CONSTRAINT uk_variants_tenant_product_id UNIQUE (tenant_id, product_id, id);

CREATE TABLE inventory (
  id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  tenant_id   UUID        NOT NULL REFERENCES tenants(id),
  product_id  BIGINT      NOT NULL,
  variant_id  BIGINT      NOT NULL,
  available   INT         NOT NULL CONSTRAINT ck_inventory_available CHECK (available >= 0),
  reserved    INT         NOT NULL DEFAULT 0 CONSTRAINT ck_inventory_reserved CHECK (reserved >= 0),
  version     BIGINT      NOT NULL DEFAULT 0,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_inventory_tenant_variant UNIQUE (tenant_id, variant_id),
  CONSTRAINT uk_inventory_tenant_id      UNIQUE (tenant_id, id),
  CONSTRAINT fk_inventory_variant FOREIGN KEY (tenant_id, product_id, variant_id)
    REFERENCES product_variants (tenant_id, product_id, id) ON DELETE CASCADE
);
-- No index on available: it changes with every sale, and an index on it would slow each of them.
CREATE INDEX idx_inventory_tenant_product ON inventory (tenant_id, product_id, variant_id);

-- order_id gets its foreign key in the migration that creates orders.
CREATE TABLE stock_reservations (
  id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  tenant_id   UUID        NOT NULL REFERENCES tenants(id),
  order_id    BIGINT      NOT NULL,
  variant_id  BIGINT      NOT NULL,
  quantity    INT         NOT NULL CONSTRAINT ck_reservations_quantity CHECK (quantity > 0),
  status      VARCHAR(20) NOT NULL CONSTRAINT ck_reservations_status CHECK (status IN ('HELD','COMMITTED','RELEASED')),
  expires_at  TIMESTAMPTZ NOT NULL,
  version     BIGINT      NOT NULL DEFAULT 0,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uk_reservations_order_variant UNIQUE (tenant_id, order_id, variant_id),
  CONSTRAINT fk_reservations_variant FOREIGN KEY (tenant_id, variant_id) REFERENCES product_variants (tenant_id, id)
);
CREATE INDEX idx_reservations_variant ON stock_reservations (tenant_id, variant_id);
-- The expiry job only ever scans HELD rows.
CREATE INDEX idx_reservations_held_expiry ON stock_reservations (tenant_id, expires_at) WHERE status = 'HELD';

-- Who changed stock by hand, by how much and why.
CREATE TABLE stock_adjustments (
  id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  tenant_id        UUID         NOT NULL REFERENCES tenants(id),
  variant_id       BIGINT       NOT NULL,
  delta            INT          NOT NULL CONSTRAINT ck_adjustments_delta CHECK (delta <> 0),
  available_after  INT          NOT NULL,
  reason           VARCHAR(200) NOT NULL,
  adjusted_by      VARCHAR(64)  NOT NULL,
  version          BIGINT       NOT NULL DEFAULT 0,
  created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT fk_adjustments_variant FOREIGN KEY (tenant_id, variant_id)
    REFERENCES product_variants (tenant_id, id) ON DELETE CASCADE
);
CREATE INDEX idx_adjustments_variant ON stock_adjustments (tenant_id, variant_id, created_at DESC);

ALTER TABLE inventory ENABLE ROW LEVEL SECURITY;
ALTER TABLE inventory FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON inventory
  USING (tenant_id = current_setting('app.tenant_id')::uuid)
  WITH CHECK (tenant_id = current_setting('app.tenant_id')::uuid);

ALTER TABLE stock_reservations ENABLE ROW LEVEL SECURITY;
ALTER TABLE stock_reservations FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON stock_reservations
  USING (tenant_id = current_setting('app.tenant_id')::uuid)
  WITH CHECK (tenant_id = current_setting('app.tenant_id')::uuid);

ALTER TABLE stock_adjustments ENABLE ROW LEVEL SECURITY;
ALTER TABLE stock_adjustments FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON stock_adjustments
  USING (tenant_id = current_setting('app.tenant_id')::uuid)
  WITH CHECK (tenant_id = current_setting('app.tenant_id')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE ON inventory, stock_reservations TO shop_app, shop_platform;
-- The audit trail is append-only for the application.
GRANT SELECT, INSERT ON stock_adjustments TO shop_app, shop_platform;
