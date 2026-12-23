package com.shop.tenant.application;

import com.shop.common.tenant.TenantId;
import com.shop.tenant.domain.Tenant;
import java.util.List;
import java.util.Optional;

/** Finds shops. Reads only tables that have no Row-Level Security, so it works before a tenant is bound. */
public interface TenantDirectory {

  Optional<Tenant> findByHost(String host);

  Optional<Tenant> findById(TenantId id);

  Optional<Tenant> findBySlug(String slug);

  /** Every shop, suspended ones included, for jobs that visit each shop in turn. */
  List<TenantId> allIds();

  /** Drops cached entries after a shop or its domains change. */
  void refresh();
}
