package com.shop.common.domain;

import com.shop.common.tenant.TenantContext;
import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import java.util.UUID;
import lombok.Getter;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.FilterDef;
import org.hibernate.annotations.ParamDef;

/**
 * Base for every tenant-owned row. The tenant comes only from {@link TenantContext}, so callers
 * cannot choose it. PostgreSQL Row-Level Security enforces the same rule independently.
 */
@MappedSuperclass
@Getter
@FilterDef(
    name = TenantEntity.TENANT_FILTER,
    parameters = @ParamDef(name = TenantEntity.TENANT_PARAM, type = UUID.class),
    defaultCondition = "tenant_id = :" + TenantEntity.TENANT_PARAM)
@Filter(name = TenantEntity.TENANT_FILTER)
public abstract class TenantEntity extends BaseEntity {

  public static final String TENANT_FILTER = "tenant";
  public static final String TENANT_PARAM = "tenantId";

  @Column(name = "tenant_id", nullable = false, updatable = false)
  private UUID tenantId;

  @PrePersist
  void stampTenant() {
    this.tenantId = TenantContext.require().value();
  }
}
