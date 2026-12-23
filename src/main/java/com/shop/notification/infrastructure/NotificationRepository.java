package com.shop.notification.infrastructure;

import com.shop.notification.domain.Notification;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

  Page<Notification> findByCustomerIdOrderByIdDesc(Long customerId, Pageable page);

  Optional<Notification> findByIdAndCustomerId(Long id, Long customerId);

  /** The new id, or empty when the customer was already told. */
  @Query(value = """
      INSERT INTO notifications (tenant_id, customer_id, source_key, title, link)
      VALUES (:tenant, :customer, :source, :title, :link)
      ON CONFLICT (tenant_id, customer_id, source_key) DO NOTHING
      RETURNING id""", nativeQuery = true)
  Optional<Long> insertOnce(@Param("tenant") UUID tenant, @Param("customer") Long customerId,
      @Param("source") String sourceKey, @Param("title") String title, @Param("link") String link);
}
