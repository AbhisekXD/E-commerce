package com.shop.catalog.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.shop.catalog.application.port.ProductContentPort;
import com.shop.catalog.application.port.ProductContentPort.Content;
import com.shop.catalog.domain.Category;
import com.shop.catalog.domain.Product;
import com.shop.catalog.infrastructure.CategoryRepository;
import com.shop.catalog.infrastructure.ProductRepository;
import com.shop.common.event.EventPublisher;
import com.shop.common.event.ProductChangedEvent;
import com.shop.common.exception.BusinessException;
import com.shop.common.exception.NotFoundException;
import com.shop.media.application.port.MediaQueryPort;
import com.shop.media.application.port.MediaQueryPort.ImageRef;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

class ProductChangesTest {

  private final ProductRepository products = mock();
  private final CategoryRepository categories = mock();
  private final ProductContentPort content = mock();
  private final MediaQueryPort media = mock();
  private final EventPublisher events = mock();
  private final EntityManager em = mock();
  private final ProductChanges changes = new ProductChanges(products, categories, content, media, events, em);
  private final Product mug = Product.of("mug", "Mug", 3L);

  @BeforeEach
  void stored() {
    ReflectionTestUtils.setField(mug, "id", 1L);
    ReflectionTestUtils.setField(mug, "version", 4L);
    when(products.findById(1L)).thenReturn(Optional.of(mug));
    doAnswer(call -> {
      ReflectionTestUtils.setField(mug, "version", 5L);
      return null;
    }).when(em).lock(mug, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
  }

  private ProductChangedEvent announced() {
    changes.productChanged(1L);
    var event = ArgumentCaptor.forClass(ProductChangedEvent.class);
    verify(events).publish(event.capture());
    return event.getValue();
  }

  @Test
  void eventIsAFullSnapshotWithTheNewVersion() {
    mug.addVariant("MUG", new BigDecimal("199"), null, Set.of());
    when(categories.findById(3L)).thenReturn(Optional.of(Category.named("Kitchen")));
    when(content.find(1L)).thenReturn(Optional.of(new Content("Blue glaze", Map.of())));
    when(media.imagesOf(List.of(1L))).thenReturn(Map.of(1L, List.of(new ImageRef(8L, null, "http://cdn/mug.jpg"))));

    var price = new BigDecimal("199.00");
    assertThat(announced()).isEqualTo(new ProductChangedEvent(1L, "mug", "Mug", 3L, "Kitchen", true, price, price,
        "Blue glaze", "http://cdn/mug.jpg", 5));
  }

  @Test
  void productThatCannotBeBoughtIsAnnouncedAsInactive() {
    when(media.imagesOf(any())).thenReturn(Map.of());
    var event = announced();
    assertThat(event.active()).isFalse();
    assertThat(event.minPrice()).isNull();
  }

  @Test
  void imagesNeedAnExistingProductAndItsOwnOptionValue() {
    assertThatThrownBy(() -> changes.requireProduct(2L, null)).isInstanceOf(NotFoundException.class);
    when(products.existsByIdAndDeletedAtIsNull(1L)).thenReturn(true);
    changes.requireProduct(1L, null);
    assertThatThrownBy(() -> changes.requireProduct(1L, 5L)).isInstanceOf(BusinessException.class);
  }
}
