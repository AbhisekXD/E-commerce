package com.shop.customer.domain;

import com.shop.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "customers")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Customer extends TenantEntity {

  @Column(nullable = false, updatable = false)
  private UUID keycloakId;

  @Column(nullable = false)
  private String email;

  private String fullName;

  public void rename(String newName) {
    this.fullName = newName;
  }
}
