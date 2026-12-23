package com.shop.fakes;

import com.shop.catalog.application.port.CatalogQueryPort;
import java.util.Collection;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** TEMPORARY, see package-info. Reads the catalog tables directly. */
@Component
@RequiredArgsConstructor
class FakeCatalog implements CatalogQueryPort {

  private final JdbcClient jdbc;

  @Override
  @Transactional
  public Map<Long, VariantSnapshot> variants(Collection<Long> variantIds) {
    return jdbc.sql("""
            SELECT v.id, v.product_id, p.slug, p.name, v.sku, v.price, v.mrp, v.active AND p.active AS sellable
            FROM product_variants v JOIN products p ON p.tenant_id = v.tenant_id AND p.id = v.product_id
            WHERE v.id IN (:ids)""")
        .param("ids", variantIds)
        .query((rs, row) -> new VariantSnapshot(rs.getLong("id"), rs.getLong("product_id"), rs.getString("slug"),
            rs.getString("name"), "", rs.getString("sku"), rs.getBigDecimal("price"), rs.getBigDecimal("mrp"), null,
            rs.getBoolean("sellable")))
        .list().stream().collect(Collectors.toMap(VariantSnapshot::variantId, Function.identity()));
  }
}
