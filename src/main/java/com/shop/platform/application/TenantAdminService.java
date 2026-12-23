package com.shop.platform.application;

import com.shop.common.exception.DuplicateResourceException;
import com.shop.common.exception.NotFoundException;
import com.shop.platform.infrastructure.PlatformDatabase;
import com.shop.tenant.application.TenantDirectory;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/** Creates and suspends shops, across tenants. */
@Service
@RequiredArgsConstructor
public class TenantAdminService {

  private static final List<String> DEFAULT_CATEGORIES = List.of("New arrivals", "Offers");

  private final PlatformDatabase db;
  private final TenantDirectory directory;

  public record ShopSummary(UUID id, String slug, String name, String status, String plan, Instant createdAt) {}

  public ShopSummary create(String slug, String name, String plan) {
    UUID id;
    try {
      id = db.inTransaction(() -> {
        UUID created = db.jdbc().sql("INSERT INTO tenants (slug, name, status, plan) VALUES (?, ?, 'ACTIVE', ?) RETURNING id")
            .params(slug, name, plan).query(UUID.class).single();
        DEFAULT_CATEGORIES.forEach(category ->
            db.jdbc().sql("INSERT INTO categories (tenant_id, name) VALUES (?, ?)").params(created, category).update());
        return created;
      });
    } catch (DuplicateKeyException e) {
      throw new DuplicateResourceException("slug", slug);
    }
    directory.refresh(); // an earlier lookup may have cached "no such shop"
    return get(id);
  }

  public List<ShopSummary> list(int page, int size) {
    return db.jdbc().sql(SELECT + "ORDER BY created_at DESC, id LIMIT ? OFFSET ?")
        .params(size, (long) page * size).query(TenantAdminService::map).list();
  }

  public long count() {
    return db.jdbc().sql("SELECT count(*) FROM tenants").query(Long.class).single();
  }

  public ShopSummary setStatus(UUID id, boolean active) {
    int changed = db.jdbc().sql("UPDATE tenants SET status = ?, version = version + 1, updated_at = now() WHERE id = ?")
        .params(active ? "ACTIVE" : "SUSPENDED", id).update();
    if (changed == 0) {
      throw new NotFoundException("Shop", id);
    }
    directory.refresh();
    return get(id);
  }

  private static final String SELECT = "SELECT id, slug, name, status, plan, created_at FROM tenants ";

  private ShopSummary get(UUID id) {
    return db.jdbc().sql(SELECT + "WHERE id = ?").param(id).query(TenantAdminService::map).optional()
        .orElseThrow(() -> new NotFoundException("Shop", id));
  }

  private static ShopSummary map(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
    return new ShopSummary(rs.getObject("id", UUID.class), rs.getString("slug"), rs.getString("name"),
        rs.getString("status"), rs.getString("plan"), rs.getObject("created_at", OffsetDateTime.class).toInstant());
  }
}
