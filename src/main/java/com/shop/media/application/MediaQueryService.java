package com.shop.media.application;

import com.shop.media.application.port.MediaQueryPort;
import com.shop.media.domain.Media;
import com.shop.media.infrastructure.MediaRepository;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class MediaQueryService implements MediaQueryPort {

  private final MediaRepository media;
  private final ObjectStorage storage;

  @Override
  @Transactional(readOnly = true)
  public Map<Long, List<ImageRef>> imagesOf(Collection<Long> productIds) {
    if (productIds.isEmpty()) {
      return Map.of();
    }
    return media.findByProductIdInOrderById(productIds).stream().collect(Collectors.groupingBy(Media::getProductId,
        Collectors.mapping(m -> new ImageRef(m.getId(), m.getOptionValueId(), storage.publicUrl(m.displayKey())),
            Collectors.toList())));
  }
}
