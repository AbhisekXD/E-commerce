package com.shop.common.tenant;

import java.util.Objects;
import java.util.UUID;

public record TenantId(UUID value) {

  public TenantId {
    Objects.requireNonNull(value, "tenant id");
  }

  @Override
  public String toString() {
    return value.toString();
  }
}
