-- One row per customer. It is the lock and the change counter for all of that customer's items.
CREATE TABLE carts (
  id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  tenant_id   UUID         NOT NULL REFERENCES tenants(id),
  customer_id BIGINT       NOT NULL,
  revision    BIGINT       NOT NULL DEFAULT 0,                   -- sent to clients as the cart version
  version     BIGINT       NOT NULL DEFAULT 0,
  created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT uk_carts_customer UNIQUE (tenant_id, customer_id),
  CONSTRAINT fk_carts_customer FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id)
);

CREATE TABLE cart_items (
  id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  tenant_id   UUID         NOT NULL REFERENCES tenants(id),
  customer_id BIGINT       NOT NULL,
  variant_id  BIGINT       NOT NULL,
  quantity    INT          NOT NULL CONSTRAINT ck_cart_items_quantity CHECK (quantity BETWEEN 1 AND 20),
  version     BIGINT       NOT NULL DEFAULT 0,
  created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT uk_cart_items_customer_variant UNIQUE (tenant_id, customer_id, variant_id),
  CONSTRAINT fk_cart_items_cart FOREIGN KEY (tenant_id, customer_id)
    REFERENCES carts (tenant_id, customer_id) ON DELETE CASCADE,
  CONSTRAINT fk_cart_items_variant FOREIGN KEY (tenant_id, variant_id)
    REFERENCES product_variants (tenant_id, id) ON DELETE CASCADE
);
CREATE INDEX idx_cart_items_variant ON cart_items (tenant_id, variant_id);

CREATE TABLE wishlist_items (
  id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  tenant_id   UUID         NOT NULL REFERENCES tenants(id),
  customer_id BIGINT       NOT NULL,
  variant_id  BIGINT       NOT NULL,
  version     BIGINT       NOT NULL DEFAULT 0,
  created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT uk_wishlist_customer_variant UNIQUE (tenant_id, customer_id, variant_id),
  CONSTRAINT fk_wishlist_customer FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id),
  CONSTRAINT fk_wishlist_variant FOREIGN KEY (tenant_id, variant_id)
    REFERENCES product_variants (tenant_id, id) ON DELETE CASCADE
);
CREATE INDEX idx_wishlist_variant ON wishlist_items (tenant_id, variant_id);   -- who wants this item

ALTER TABLE carts ENABLE ROW LEVEL SECURITY;
ALTER TABLE carts FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON carts
  USING (tenant_id = current_setting('app.tenant_id')::uuid)
  WITH CHECK (tenant_id = current_setting('app.tenant_id')::uuid);

ALTER TABLE cart_items ENABLE ROW LEVEL SECURITY;
ALTER TABLE cart_items FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON cart_items
  USING (tenant_id = current_setting('app.tenant_id')::uuid)
  WITH CHECK (tenant_id = current_setting('app.tenant_id')::uuid);

ALTER TABLE wishlist_items ENABLE ROW LEVEL SECURITY;
ALTER TABLE wishlist_items FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON wishlist_items
  USING (tenant_id = current_setting('app.tenant_id')::uuid)
  WITH CHECK (tenant_id = current_setting('app.tenant_id')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE ON carts, cart_items, wishlist_items TO shop_app, shop_platform;
