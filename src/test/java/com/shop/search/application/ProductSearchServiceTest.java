package com.shop.search.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.shop.catalog.application.ProductCard;
import com.shop.catalog.application.ProductListService;
import com.shop.inventory.application.port.StockStatus;
import com.shop.search.application.ProductIndex.Hits;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;

class ProductSearchServiceTest {

  private final ProductIndex index = mock(ProductIndex.class);
  private final ProductListService catalog = mock(ProductListService.class);
  private final ProductSearchService service = new ProductSearchService(index, catalog);

  @Test
  void showsWhatTheCatalogKnowsAboutTheHits() {
    var card = new ProductCard(2L, "p-2", "Tee", 1L, BigDecimal.ONE, BigDecimal.ONE, null, null, StockStatus.IN_STOCK);
    when(index.search("tee", 7L, 20, 20)).thenReturn(new Hits(List.of(2L, 3L), 22));
    when(catalog.cards(List.of(2L, 3L))).thenReturn(List.of(card)); // 3 was just switched off

    var page = service.search("tee", 7L, PageRequest.of(1, 20));

    assertThat(page.getContent()).containsExactly(card);
    assertThat(page.getTotalPages()).isEqualTo(2);
  }

  @Test
  void veryDeepPagesAreEmpty() {
    assertThat(service.search("tee", null, PageRequest.of(500, 20)).getContent()).isEmpty();
    verifyNoInteractions(index, catalog);
  }
}
