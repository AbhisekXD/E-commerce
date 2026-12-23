package com.shop.common.tenant;

import java.util.Objects;
import java.util.Optional;

/** The tenant of the current unit of work. Bound for a scope only, so it can never leak to another request. */
public final class TenantContext {

  public static final ScopedValue<TenantId> CURRENT = ScopedValue.newInstance();

  private TenantContext() {
    throw new AssertionError("utility class");
  }

  public static TenantId require() {
    if (!CURRENT.isBound()) {
      throw new IllegalStateException("No tenant in context");
    }
    return CURRENT.get();
  }

  public static Optional<TenantId> current() {
    return CURRENT.isBound() ? Optional.of(CURRENT.get()) : Optional.empty();
  }

  public static void runAs(TenantId tenant, Runnable action) {
    ScopedValue.where(CURRENT, Objects.requireNonNull(tenant, "tenant")).run(action);
  }

  /** Runs the action with the tenant bound; whatever it throws reaches the caller unchanged. */
  public static <T, X extends Throwable> T callAs(
      TenantId tenant, ScopedValue.CallableOp<? extends T, X> action) throws X {
    return ScopedValue.where(CURRENT, Objects.requireNonNull(tenant, "tenant")).call(action);
  }
}
