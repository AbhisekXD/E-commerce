-- Product images. The files live in object storage under tenants/{tenant_id}/; this table lists the confirmed ones.
CREATE TABLE media (
  id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  tenant_id         UUID         NOT NULL REFERENCES tenants(id),
  product_id        BIGINT       NOT NULL,
  option_value_id   BIGINT,                                      -- e.g. the colour this image shows
  object_key        VARCHAR(255) NOT NULL,
  content_type      VARCHAR(40)  NOT NULL,
  size_bytes        BIGINT       NOT NULL CONSTRAINT ck_media_size CHECK (size_bytes > 0),
  renditions_ready  BOOLEAN      NOT NULL DEFAULT FALSE,         -- resized copies exist next to the original
  version           BIGINT       NOT NULL DEFAULT 0,
  created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT uk_media_tenant_key UNIQUE (tenant_id, object_key),
  CONSTRAINT uk_media_tenant_id  UNIQUE (tenant_id, id),
  CONSTRAINT ck_media_key_in_tenant CHECK (object_key LIKE 'tenants/' || tenant_id::text || '/%'),
  CONSTRAINT fk_media_product FOREIGN KEY (tenant_id, product_id)
    REFERENCES products (tenant_id, id) ON DELETE CASCADE,
  CONSTRAINT fk_media_option_value FOREIGN KEY (tenant_id, option_value_id)
    REFERENCES product_option_values (tenant_id, id) ON DELETE SET NULL (option_value_id)
);
CREATE INDEX idx_media_product      ON media (tenant_id, product_id, id);
CREATE INDEX idx_media_option_value ON media (tenant_id, option_value_id) WHERE option_value_id IS NOT NULL;

ALTER TABLE media ENABLE ROW LEVEL SECURITY;
ALTER TABLE media FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON media
  USING (tenant_id = current_setting('app.tenant_id')::uuid)
  WITH CHECK (tenant_id = current_setting('app.tenant_id')::uuid);

GRANT SELECT, INSERT, UPDATE, DELETE ON media TO shop_app, shop_platform;
