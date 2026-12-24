-- A removed product keeps its rows, because orders, stock holds and their audit trail refer to them.
-- Its web address and item codes become free again.
ALTER TABLE products         ADD COLUMN deleted_at TIMESTAMPTZ;
ALTER TABLE product_variants ADD COLUMN deleted_at TIMESTAMPTZ;
ALTER TABLE inventory        ADD COLUMN retired BOOLEAN NOT NULL DEFAULT FALSE;   -- no longer listed for the seller

ALTER TABLE products DROP CONSTRAINT uk_products_tenant_slug;
CREATE UNIQUE INDEX uk_products_tenant_slug ON products (tenant_id, slug) WHERE deleted_at IS NULL;

ALTER TABLE product_variants DROP CONSTRAINT uk_variants_tenant_sku;
CREATE UNIQUE INDEX uk_variants_tenant_sku ON product_variants (tenant_id, sku) WHERE deleted_at IS NULL;
