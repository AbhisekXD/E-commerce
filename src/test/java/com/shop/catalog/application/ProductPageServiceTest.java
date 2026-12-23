package com.shop.catalog.application;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.shop.common.bloom.MembershipFilter;
import com.shop.common.cache.TenantCache;
import com.shop.common.exception.NotFoundException;
import org.junit.jupiter.api.Test;

class ProductPageServiceTest {

  private final ProductPageLoader pages = mock(ProductPageLoader.class);
  private final TenantCache cache = mock(TenantCache.class);
  private final MembershipFilter slugs = mock(MembershipFilter.class);

  @Test
  void aMadeUpSlugReachesNeitherCacheNorDatabase() {
    when(slugs.mightContain("made-up")).thenReturn(false);
    var service = new ProductPageService(pages, cache, slugs, null, null, null);

    assertThatThrownBy(() -> service.get("made-up")).isInstanceOf(NotFoundException.class);
    verifyNoInteractions(pages, cache);
  }
}
