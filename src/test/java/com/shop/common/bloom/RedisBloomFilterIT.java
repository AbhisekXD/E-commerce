package com.shop.common.bloom;

import static org.assertj.core.api.Assertions.assertThat;

import com.shop.common.tenant.TenantContext;
import com.shop.common.tenant.TenantId;
import com.shop.support.AbstractIntegrationTest;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class RedisBloomFilterIT extends AbstractIntegrationTest {

  @Autowired MembershipFilter filter;
  private final TenantId shop = new TenantId(UUID.randomUUID());

  @Test
  void neverDeniesAKnownValueAndRarelyMistakesAnUnknownOne() {
    List<String> known = IntStream.range(0, 2_000).mapToObj(i -> "known-" + i).toList();
    TenantContext.runAs(shop, () -> {
      filter.add(known);
      filter.markReady();
      assertThat(known).allMatch(filter::mightContain);
      long mistaken = IntStream.range(0, 1_000).filter(i -> filter.mightContain("unknown-" + i)).count();
      assertThat(mistaken).isLessThan(10);
    });
  }

  @Test
  void claimsNothingUntilItIsReady() {
    TenantContext.runAs(shop, () -> {
      assertThat(filter.isReady()).isFalse();
      assertThat(filter.mightContain("anything")).isTrue();
      filter.markReady();
      assertThat(filter.mightContain("anything")).isFalse();
    });
  }

  @Test
  void shopsDoNotShareValues() {
    var other = new TenantId(UUID.randomUUID());
    TenantContext.runAs(shop, () -> filter.add(List.of("tee")));
    TenantContext.runAs(other, () -> {
      filter.markReady();
      assertThat(filter.mightContain("tee")).isFalse();
    });
  }
}
