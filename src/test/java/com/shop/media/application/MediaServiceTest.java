package com.shop.media.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.shop.catalog.application.port.ProductImagePort;
import com.shop.common.event.EventPublisher;
import com.shop.common.event.MediaUploadedEvent;
import com.shop.common.exception.BusinessException;
import com.shop.common.tenant.TenantContext;
import com.shop.common.tenant.TenantId;
import com.shop.media.application.ObjectStorage.ObjectInfo;
import com.shop.media.infrastructure.MediaRepository;
import com.shop.support.TestImages;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.transaction.PlatformTransactionManager;

class MediaServiceTest {

  private final TenantId tenant = new TenantId(UUID.randomUUID());
  private final String key = "tenants/" + tenant + "/products/1/a.jpg";
  private final ObjectStorage storage = mock();
  private final MediaRepository media = mock();
  private final ProductImagePort products = mock();
  private final EventPublisher events = mock();
  private final MediaService service =
      new MediaService(storage, media, products, events, mock(PlatformTransactionManager.class));

  @BeforeEach
  void uploaded() {
    when(storage.stat(key)).thenReturn(Optional.of(new ObjectInfo(100, "image/jpeg")));
    when(storage.readStart(any(), anyInt())).thenReturn(TestImages.image("jpg", 1, 1));
    when(storage.publicUrl(key)).thenReturn("http://cdn/a.jpg");
  }

  private MediaService.MediaView confirm(String uploadedKey) {
    return TenantContext.<MediaService.MediaView, RuntimeException>callAs(tenant, () -> service.confirm(1L, uploadedKey, null));
  }

  private void assertRefused() {
    assertThatThrownBy(() -> confirm(key)).isInstanceOf(BusinessException.class);
    verify(media, never()).saveAndFlush(any());
  }

  @Test
  void confirmedImageIsStoredAndAnnounced() {
    assertThat(confirm(key).url()).isEqualTo("http://cdn/a.jpg");
    verify(events).publish(new MediaUploadedEvent(null, 1L, key, "image/jpeg"));
    verify(products).productChanged(1L);
  }

  @ParameterizedTest
  @CsvSource({"image/svg+xml, 10", "image/png, 0", "image/png, 10485761"})
  void onlySmallImagesMayBeUploaded(String type, long size) {
    assertThatThrownBy(() -> service.uploadUrl(1L, type, size)).isInstanceOf(BusinessException.class);
  }

  @Test
  void storedFileIsCheckedAgain() {
    when(storage.stat(key)).thenReturn(Optional.of(new ObjectInfo(MediaService.MAX_BYTES + 1, "image/jpeg")));
    assertRefused();
    when(storage.stat(key)).thenReturn(Optional.of(new ObjectInfo(100, "text/html")));
    assertRefused();
    when(storage.stat(key)).thenReturn(Optional.of(new ObjectInfo(100, "image/png"))); // but the bytes are a JPEG
    assertRefused();
  }

  @Test
  void keysOfOtherShopsAndProductsAreRefused() {
    assertThatThrownBy(() -> confirm("tenants/" + UUID.randomUUID() + "/products/1/a.jpg")).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> confirm(key.replace("products/1/", "products/2/"))).isInstanceOf(BusinessException.class);
  }
}
