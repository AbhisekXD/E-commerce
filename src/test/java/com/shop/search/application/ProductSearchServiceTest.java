package com.shop.search.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.shop.catalog.application.port.ProductCardPort;
import com.shop.catalog.application.port.ProductCardPort.ProductCard;
import com.shop.search.application.ProductIndex.Hit;
import com.shop.search.application.ProductIndex.Hits;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageRequest;

class ProductSearchServiceTest {

  private final ProductIndex index = mock(ProductIndex.class);
  @SuppressWarnings("unchecked")
  private final ObjectProvider<ProductCardPort> catalog = mock(ObjectProvider.class);
  private final ProductSearchService service = new ProductSearchService(index, catalog);

  private static Hit hit(long id) {
    return new Hit(id, "p-" + id, "Old name", 1L, BigDecimal.ONE, BigDecimal.TEN, "img");
  }

  @BeforeEach
  void twoHits() {
    when(index.search(any(), any(), anyInt(), anyInt())).thenReturn(new Hits(List.of(hit(2), hit(1), hit(3)), 3));
  }

  @Test
  void showsCurrentCatalogDataInTheOrderOfTheIndex() {
    var one = new ProductCard(1L, "p-1", "New", 1L, BigDecimal.ONE, BigDecimal.ONE, null, null, "IN_STOCK");
    var two = new ProductCard(2L, "p-2", "New", 1L, BigDecimal.ONE, BigDecimal.ONE, null, null, "LOW_STOCK");
    when(catalog.getIfAvailable()).thenReturn(ids -> Map.of(1L, one, 2L, two)); // 3 was just switched off

    assertThat(service.search("tee", null, PageRequest.of(0, 20)).getContent()).containsExactly(two, one);
  }

  @Test
  void fallsBackToTheIndexedDataWithoutACatalog() {
    var cards = service.search("tee", null, PageRequest.of(0, 20)).getContent();
    assertThat(cards).extracting(ProductCard::id).containsExactly(2L, 1L, 3L);
    assertThat(cards.getFirst().stock()).isNull();
  }

  @Test
  void veryDeepPagesAreEmpty() {
    var page = service.search("tee", null, PageRequest.of(500, 20));
    assertThat(page.getContent()).isEmpty();
    verifyNoInteractions(index);
  }
}
