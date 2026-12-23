package com.shop.tenant.infrastructure;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.shop.common.tenant.TenantId;
import com.shop.tenant.application.TenantDirectory;
import com.shop.tenant.domain.Tenant;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JdbcTenantDirectory implements TenantDirectory {

  private static final String SELECT = "SELECT t.id, t.slug, t.name, t.status, t.settings::text AS settings FROM tenants t ";
  private static final TypeReference<Map<String, Object>> SETTINGS = new TypeReference<>() {};

  private final JdbcClient jdbc;
  private final ObjectMapper json;

  /** Misses are cached too, so requests for unknown hosts do not reach the database each time. */
  private final Cache<String, Optional<Tenant>> cache =
      Caffeine.newBuilder().maximumSize(10_000).expireAfterWrite(Duration.ofMinutes(1)).build();

  JdbcTenantDirectory(JdbcClient jdbc, ObjectMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  @Override
  public Optional<Tenant> findByHost(String host) {
    return cached("host:" + host, () -> jdbc
        .sql(SELECT + "JOIN tenant_domains d ON d.tenant_id = t.id WHERE d.domain = ? AND d.verified")
        .param(host).query(this::map).optional());
  }

  @Override
  public Optional<Tenant> findById(TenantId id) {
    return cached("id:" + id, () -> jdbc.sql(SELECT + "WHERE t.id = ?").param(id.value()).query(this::map).optional());
  }

  @Override
  public Optional<Tenant> findBySlug(String slug) {
    return cached("slug:" + slug, () -> jdbc.sql(SELECT + "WHERE t.slug = ?").param(slug).query(this::map).optional());
  }

  @Override
  public List<TenantId> allIds() {
    return jdbc.sql("SELECT id FROM tenants ORDER BY id").query(UUID.class).list().stream().map(TenantId::new).toList();
  }

  @Override
  public void refresh() {
    cache.invalidateAll();
  }

  private Optional<Tenant> cached(String key, Supplier<Optional<Tenant>> load) {
    return cache.get(key, k -> load.get());
  }

  private Tenant map(ResultSet rs, int row) throws SQLException {
    try {
      return new Tenant(new TenantId(rs.getObject("id", UUID.class)), rs.getString("slug"), rs.getString("name"),
          "ACTIVE".equals(rs.getString("status")), json.readValue(rs.getString("settings"), SETTINGS));
    } catch (JsonProcessingException e) {
      throw new SQLException("Unreadable tenant settings", e);
    }
  }
}
