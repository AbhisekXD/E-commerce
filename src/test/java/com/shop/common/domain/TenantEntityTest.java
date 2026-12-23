package com.shop.common.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import com.shop.common.tenant.TenantContext;
import com.shop.common.tenant.TenantId;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TenantEntityTest {

  private static final class Row extends TenantEntity {}

  @Test
  void isStampedWithTheBoundTenant() {
    var tenant = new TenantId(UUID.randomUUID());
    var row = new Row();
    TenantContext.runAs(tenant, row::stampTenant);
    assertThat(row.getTenantId()).isEqualTo(tenant.value());
  }

  @Test
  void cannotBePersistedWithoutATenant() {
    var row = new Row();
    assertThatIllegalStateException().isThrownBy(row::stampTenant).withMessage("No tenant in context");
    assertThat(row.getTenantId()).isNull();
  }

  @Test
  void newEntityHasNoGeneratedState() {
    var row = new Row();
    assertThat(row.getId()).isNull();
    assertThat(row.getVersion()).isNull();
    assertThat(row.getCreatedAt()).isNull();
    assertThat(row.getUpdatedAt()).isNull();
  }
}
