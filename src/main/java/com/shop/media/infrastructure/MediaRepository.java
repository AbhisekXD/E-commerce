package com.shop.media.infrastructure;

import com.shop.media.domain.Media;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MediaRepository extends JpaRepository<Media, Long> {

  Optional<Media> findByObjectKey(String objectKey);

  List<Media> findByProductIdInOrderById(Collection<Long> productIds);

  /** Returns 0 when another worker already did it. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("update versioned Media m set m.renditionsReady = true where m.id = :id and m.renditionsReady = false")
  int markRenditionsReady(@Param("id") Long id);
}
