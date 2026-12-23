-- Keycloak owns credentials; this links a Keycloak user to orders within one shop.
CREATE TABLE customers (
  id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  tenant_id   UUID         NOT NULL REFERENCES tenants(id),
  keycloak_id UUID         NOT NULL,
  email       VARCHAR(254) NOT NULL,
  full_name   VARCHAR(120),
  version     BIGINT       NOT NULL DEFAULT 0,
  created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT uk_customers_tenant_kc UNIQUE (tenant_id, keycloak_id),
  CONSTRAINT uk_customers_tenant_id UNIQUE (tenant_id, id)       -- target for composite foreign keys
);

-- current_setting without missing_ok raises an error when no tenant is set, so a
-- forgotten tenant context fails loudly instead of returning everything.
ALTER TABLE customers ENABLE ROW LEVEL SECURITY;
ALTER TABLE customers FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON customers
  USING (tenant_id = current_setting('app.tenant_id')::uuid)
  WITH CHECK (tenant_id = current_setting('app.tenant_id')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE ON customers TO shop_app, shop_platform;
