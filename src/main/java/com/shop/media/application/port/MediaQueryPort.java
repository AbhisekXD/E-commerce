package com.shop.media.application.port;

import java.util.Collection;
import java.util.List;
import java.util.Map;

public interface MediaQueryPort {

  /** {@code optionValueId} is null for images that show the product in general. */
  record ImageRef(Long id, Long optionValueId, String url) {}

  /** Keyed by product id, oldest image first. Products without images are missing from the result. */
  Map<Long, List<ImageRef>> imagesOf(Collection<Long> productIds);
}
