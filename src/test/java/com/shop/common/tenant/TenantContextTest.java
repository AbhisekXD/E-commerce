package com.shop.common.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class TenantContextTest {

  private final TenantId a = new TenantId(UUID.randomUUID());
  private final TenantId b = new TenantId(UUID.randomUUID());

  @Test
  void requireFailsWhenNothingIsBound() {
    assertThatIllegalStateException().isThrownBy(TenantContext::require);
    assertThat(TenantContext.current()).isEmpty();
  }

  @Test
  void bindingEndsWithTheScope() {
    TenantId seen = TenantContext.callAs(a, TenantContext::require);
    assertThat(seen).isEqualTo(a);
    assertThat(TenantContext.current()).isEmpty();
  }

  @Test
  void nestedScopeRestoresTheOuterTenant() {
    TenantContext.runAs(a, () -> {
      TenantContext.runAs(b, () -> assertThat(TenantContext.current()).contains(b));
      assertThat(TenantContext.require()).isEqualTo(a);
    });
  }

  @Test
  void checkedExceptionPassesThroughAndUnbinds() {
    var failure = new IOException("disk");
    assertThatExceptionOfType(IOException.class)
        .isThrownBy(() -> TenantContext.callAs(a, () -> { throw failure; }))
        .isSameAs(failure);
    assertThat(TenantContext.current()).isEmpty();
  }

  @Test
  void isNotVisibleInAnotherThread() throws Exception {
    try (var exec = Executors.newVirtualThreadPerTaskExecutor()) {
      Callable<Boolean> bound = () -> TenantContext.current().isPresent();
      var inOtherThread = TenantContext.callAs(a, () -> exec.submit(bound));
      assertThat(inOtherThread.get()).isFalse();
    }
  }

  @Test
  void rejectsNullTenant() {
    assertThatNullPointerException().isThrownBy(() -> new TenantId(null));
    assertThatNullPointerException().isThrownBy(() -> TenantContext.runAs(null, () -> {}));
  }

  @Test
  void tenantIdPrintsAsPlainUuid() {
    assertThat(a).hasToString(a.value().toString());
  }
}
