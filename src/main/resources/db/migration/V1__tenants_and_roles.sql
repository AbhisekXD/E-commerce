-- Roles are cluster-wide, so another database on the same server may already have created them.
DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'shop_app') THEN
    EXECUTE format('CREATE ROLE shop_app LOGIN PASSWORD %L', '${shop_app_password}');
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'shop_platform') THEN
    EXECUTE format('CREATE ROLE shop_platform LOGIN PASSWORD %L', '${shop_platform_password}');
  END IF;
END
$$;

-- shop_app serves requests and is always subject to RLS.
-- shop_platform runs cross-tenant jobs (outbox relay, reservation expiry) and bypasses it.
ALTER ROLE shop_app      NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
ALTER ROLE shop_platform NOSUPERUSER NOCREATEDB NOCREATEROLE BYPASSRLS;

GRANT USAGE ON SCHEMA public TO shop_app, shop_platform;

CREATE TABLE tenants (
  id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
  slug        VARCHAR(60)  NOT NULL,
  name        VARCHAR(120) NOT NULL,
  status      VARCHAR(20)  NOT NULL CHECK (status IN ('ACTIVE','SUSPENDED')),
  plan        VARCHAR(20)  NOT NULL DEFAULT 'BASIC',
  settings    JSONB        NOT NULL DEFAULT '{}',   -- currency, theme, low-stock threshold
  version     BIGINT       NOT NULL DEFAULT 0,
  created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT uk_tenants_slug UNIQUE (slug)
);

CREATE TABLE tenant_domains (
  domain      VARCHAR(253) PRIMARY KEY CHECK (domain = lower(domain)),
  tenant_id   UUID         NOT NULL REFERENCES tenants(id),
  verified    BOOLEAN      NOT NULL DEFAULT FALSE,
  version     BIGINT       NOT NULL DEFAULT 0,
  created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_tenant_domains_tenant ON tenant_domains (tenant_id);

-- No RLS here: these tables are read to find out which tenant a request belongs to.
GRANT SELECT ON tenants, tenant_domains TO shop_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON tenants, tenant_domains TO shop_platform;
