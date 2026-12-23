package com.shop.catalog.domain;

import com.shop.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "categories")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Category extends TenantEntity {

  @Column(nullable = false)
  private String name;

  public static Category named(String name) {
    var category = new Category();
    category.rename(name);
    return category;
  }

  public void rename(String newName) {
    this.name = newName.trim();
  }
}
