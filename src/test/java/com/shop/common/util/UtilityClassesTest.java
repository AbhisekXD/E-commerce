package com.shop.common.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shop.common.tenant.TenantContext;
import java.lang.reflect.Modifier;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class UtilityClassesTest {

  @ParameterizedTest
  @ValueSource(classes = {
    Preconditions.class, MoneyUtils.class, StringUtils.class, PageUtils.class, SecurityUtils.class, TenantContext.class
  })
  void areFinalAndCannotBeInstantiated(Class<?> type) throws Exception {
    assertThat(Modifier.isFinal(type.getModifiers())).isTrue();
    var constructor = type.getDeclaredConstructor();
    assertThat(Modifier.isPrivate(constructor.getModifiers())).isTrue();
    constructor.setAccessible(true);
    assertThatThrownBy(constructor::newInstance).hasCauseInstanceOf(AssertionError.class);
  }
}
