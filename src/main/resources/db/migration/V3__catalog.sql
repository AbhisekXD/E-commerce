-- Foreign-key checks bypass RLS, so every reference between tenant-owned rows includes
-- tenant_id. A row can then never point at another shop's row.

CREATE TABLE categories (
  id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  tenant_id   UUID         NOT NULL REFERENCES tenants(id),
  name        VARCHAR(120) NOT NULL,
  version     BIGINT       NOT NULL DEFAULT 0,
  created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT uk_categories_tenant_name UNIQUE (tenant_id, name),
  CONSTRAINT uk_categories_tenant_id   UNIQUE (tenant_id, id)
);

CREATE TABLE products (
  id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  tenant_id   UUID         NOT NULL REFERENCES tenants(id),
  slug        VARCHAR(160) NOT NULL,                             -- /p/classic-t-shirt
  name        VARCHAR(200) NOT NULL,
  category_id BIGINT,
  active      BOOLEAN      NOT NULL DEFAULT TRUE,
  version     BIGINT       NOT NULL DEFAULT 0,
  created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT uk_products_tenant_slug UNIQUE (tenant_id, slug),
  CONSTRAINT uk_products_tenant_id   UNIQUE (tenant_id, id),
  CONSTRAINT fk_products_category FOREIGN KEY (tenant_id, category_id) REFERENCES categories (tenant_id, id)
);

CREATE TABLE product_options (                                   -- Size, Color
  id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  tenant_id   UUID         NOT NULL REFERENCES tenants(id),
  product_id  BIGINT       NOT NULL,
  name        VARCHAR(60)  NOT NULL,
  position    SMALLINT     NOT NULL,
  version     BIGINT       NOT NULL DEFAULT 0,
  created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT uk_options_product_name UNIQUE (tenant_id, product_id, name),
  CONSTRAINT uk_options_tenant_id    UNIQUE (tenant_id, id),
  CONSTRAINT fk_options_product FOREIGN KEY (tenant_id, product_id)
    REFERENCES products (tenant_id, id) ON DELETE CASCADE
);

CREATE TABLE product_option_values (                             -- S, M, L / Red, Blue
  id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  tenant_id   UUID         NOT NULL REFERENCES tenants(id),
  option_id   BIGINT       NOT NULL,
  value       VARCHAR(60)  NOT NULL,
  swatch_hex  CHAR(7),                                           -- for color chips, nullable
  position    SMALLINT     NOT NULL,
  version     BIGINT       NOT NULL DEFAULT 0,
  created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT uk_option_values_option_value UNIQUE (tenant_id, option_id, value),
  CONSTRAINT uk_option_values_tenant_id    UNIQUE (tenant_id, id),
  CONSTRAINT fk_option_values_option FOREIGN KEY (tenant_id, option_id)
    REFERENCES product_options (tenant_id, id) ON DELETE CASCADE
);

CREATE TABLE product_variants (
  id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  tenant_id   UUID          NOT NULL REFERENCES tenants(id),
  product_id  BIGINT        NOT NULL,
  sku         VARCHAR(64)   NOT NULL,
  price       NUMERIC(12,2) NOT NULL CONSTRAINT ck_variants_price CHECK (price > 0),
  mrp         NUMERIC(12,2) CONSTRAINT ck_variants_mrp CHECK (mrp IS NULL OR mrp >= price),
  active      BOOLEAN       NOT NULL DEFAULT TRUE,
  combo_key   VARCHAR(200)  NOT NULL,                            -- sorted value ids, e.g. '12-31'
  version     BIGINT        NOT NULL DEFAULT 0,
  created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
  CONSTRAINT uk_variants_tenant_sku    UNIQUE (tenant_id, sku),
  CONSTRAINT uk_variants_product_combo UNIQUE (tenant_id, product_id, combo_key),
  CONSTRAINT uk_variants_tenant_id     UNIQUE (tenant_id, id),
  CONSTRAINT fk_variants_product FOREIGN KEY (tenant_id, product_id)
    REFERENCES products (tenant_id, id) ON DELETE CASCADE
);

CREATE TABLE variant_option_values (
  -- The default lets a JPA @ManyToMany join table, which only writes the two ids, work under RLS.
  tenant_id       UUID   NOT NULL DEFAULT current_setting('app.tenant_id')::uuid REFERENCES tenants(id),
  variant_id      BIGINT NOT NULL,
  option_value_id BIGINT NOT NULL,
  PRIMARY KEY (tenant_id, variant_id, option_value_id),
  CONSTRAINT fk_vov_variant FOREIGN KEY (tenant_id, variant_id)
    REFERENCES product_variants (tenant_id, id) ON DELETE CASCADE,
  CONSTRAINT fk_vov_option_value FOREIGN KEY (tenant_id, option_value_id)
    REFERENCES product_option_values (tenant_id, id)
);

-- The other foreign keys are already covered by the leading columns of a unique key.
CREATE INDEX idx_products_tenant_category ON products (tenant_id, category_id);
CREATE INDEX idx_products_tenant_active   ON products (tenant_id, category_id, id) WHERE active;
CREATE INDEX idx_variants_product_active  ON product_variants (tenant_id, product_id) WHERE active;
CREATE INDEX idx_vov_option_value         ON variant_option_values (tenant_id, option_value_id);

ALTER TABLE categories ENABLE ROW LEVEL SECURITY;
ALTER TABLE categories FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON categories
  USING (tenant_id = current_setting('app.tenant_id')::uuid)
  WITH CHECK (tenant_id = current_setting('app.tenant_id')::uuid);

ALTER TABLE products ENABLE ROW LEVEL SECURITY;
ALTER TABLE products FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON products
  USING (tenant_id = current_setting('app.tenant_id')::uuid)
  WITH CHECK (tenant_id = current_setting('app.tenant_id')::uuid);

ALTER TABLE product_options ENABLE ROW LEVEL SECURITY;
ALTER TABLE product_options FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON product_options
  USING (tenant_id = current_setting('app.tenant_id')::uuid)
  WITH CHECK (tenant_id = current_setting('app.tenant_id')::uuid);

ALTER TABLE product_option_values ENABLE ROW LEVEL SECURITY;
ALTER TABLE product_option_values FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON product_option_values
  USING (tenant_id = current_setting('app.tenant_id')::uuid)
  WITH CHECK (tenant_id = current_setting('app.tenant_id')::uuid);

ALTER TABLE product_variants ENABLE ROW LEVEL SECURITY;
ALTER TABLE product_variants FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON product_variants
  USING (tenant_id = current_setting('app.tenant_id')::uuid)
  WITH CHECK (tenant_id = current_setting('app.tenant_id')::uuid);

ALTER TABLE variant_option_values ENABLE ROW LEVEL SECURITY;
ALTER TABLE variant_option_values FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON variant_option_values
  USING (tenant_id = current_setting('app.tenant_id')::uuid)
  WITH CHECK (tenant_id = current_setting('app.tenant_id')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE
  ON categories, products, product_options, product_option_values, product_variants, variant_option_values
  TO shop_app, shop_platform;
