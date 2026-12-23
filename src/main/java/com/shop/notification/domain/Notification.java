package com.shop.notification.domain;

import com.shop.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "notifications")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Notification extends TenantEntity {

  @Column(nullable = false, updatable = false)
  private Long customerId;

  /** What it is about. Unique per customer, so nobody is told the same thing twice. */
  @Column(nullable = false, updatable = false)
  private String sourceKey;

  @Column(nullable = false, updatable = false)
  private String title;

  @Column(updatable = false)
  private String link;

  private Instant readAt;

  public boolean isRead() {
    return readAt != null;
  }

  /** Keeps the first time when called again. */
  public void markRead(Instant now) {
    if (readAt == null) {
      readAt = now;
    }
  }
}
