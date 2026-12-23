package com.shop.catalog.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.shop.catalog.application.port.ProductContentPort;
import com.shop.catalog.application.port.ProductContentPort.Content;
import com.shop.catalog.domain.Product;
import com.shop.catalog.infrastructure.ProductRepository;
import com.shop.media.application.port.MediaQueryPort;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

class ProductPageLoaderTest {

  private final ProductRepository products = mock(ProductRepository.class);
  private final ProductContentPort content = mock(ProductContentPort.class);
  private final MediaQueryPort media = mock(MediaQueryPort.class);
  private final ProductPageLoader loader = new ProductPageLoader(products, content, media);

  @BeforeEach
  void product() {
    Product mug = mock(Product.class);
    when(mug.getId()).thenReturn(1L);
    when(mug.activeVariants()).thenReturn(List.of());
    when(mug.getOptions()).thenReturn(List.of());
    when(products.findBySlugAndActiveTrue("mug")).thenReturn(Optional.of(mug));
    when(media.imagesOf(any())).thenReturn(Map.of());
  }

  @Test
  void withoutTheDescriptionThePageIsShownButMarkedIncomplete() {
    when(content.find(1L)).thenThrow(new DataAccessResourceFailureException("mongo is down"));
    var page = loader.load("mug");
    assertThat(page.complete()).isFalse();
    assertThat(page.content().description()).isNull();
  }

  @Test
  void aProductWithoutDescriptionIsComplete() {
    when(content.find(1L)).thenReturn(Optional.empty());
    assertThat(loader.load("mug").complete()).isTrue();
    when(content.find(1L)).thenReturn(Optional.of(new Content("Stoneware", Map.of())));
    assertThat(loader.load("mug").content().description()).isEqualTo("Stoneware");
  }
}
