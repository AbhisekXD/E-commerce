package com.shop.catalog.domain;

import com.shop.common.domain.TenantEntity;
import com.shop.common.util.Preconditions;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "products")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Product extends TenantEntity {

  /** Part of the public URL, so it never changes. */
  @Column(nullable = false, updatable = false)
  private String slug;

  @Column(nullable = false)
  private String name;

  private Long categoryId;

  @Column(nullable = false)
  private boolean active = true;

  private Instant deletedAt;

  @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
  @OrderBy("position")
  private List<ProductOption> options = new ArrayList<>();

  @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
  @OrderBy("id")
  private List<ProductVariant> variants = new ArrayList<>();

  public static Product of(String slug, String name, Long categoryId) {
    var product = new Product();
    product.slug = slug;
    product.rename(name);
    product.categoryId = categoryId;
    return product;
  }

  public ProductOption addOption(String optionName, List<OptionValueSpec> values) {
    Preconditions.check(options.stream().noneMatch(o -> o.getName().equalsIgnoreCase(optionName.trim())),
        "Option %s is listed twice".formatted(optionName));
    var option = ProductOption.of(this, optionName, options.size(), values);
    options.add(option);
    return option;
  }

  /** Adds one combination: exactly one value for every option, and no combination twice. */
  public ProductVariant addVariant(String sku, BigDecimal price, BigDecimal mrp, Set<ProductOptionValue> values) {
    long optionsUsed = values.stream().map(ProductOptionValue::getOption).distinct().count();
    Preconditions.check(values.size() == options.size() && optionsUsed == options.size(),
        "Variant %s needs one value for every option".formatted(sku));
    String key = ProductVariant.comboKey(values);
    Preconditions.check(variants.stream().noneMatch(v -> v.getComboKey().equals(key)),
        "Variant %s repeats an existing combination".formatted(sku));
    var variant = ProductVariant.of(this, sku, price, mrp, values);
    variants.add(variant);
    return variant;
  }

  public void rename(String newName) {
    this.name = newName.trim();
  }

  public void moveTo(Long newCategoryId) {
    this.categoryId = newCategoryId;
  }

  public void setActive(boolean active) {
    this.active = active;
  }

  /** Takes the product out of the shop for good. The rows stay for the orders that refer to them. */
  public void delete(Instant now) {
    this.active = false;
    this.categoryId = null; // so the category can be deleted too
    this.deletedAt = now;
    variants.forEach(v -> v.delete(now));
  }

  public List<ProductVariant> activeVariants() {
    return variants.stream().filter(ProductVariant::isActive).toList();
  }
}
