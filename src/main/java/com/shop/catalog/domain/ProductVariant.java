package com.shop.catalog.domain;

import com.shop.common.domain.TenantEntity;
import com.shop.common.util.MoneyUtils;
import com.shop.common.util.Preconditions;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** One sellable combination, such as L / Red, with its own SKU and price. */
@Entity
@Table(name = "product_variants")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductVariant extends TenantEntity {

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  private Product product;

  @Column(nullable = false, updatable = false)
  private String sku;

  @Column(nullable = false)
  private BigDecimal price;

  private BigDecimal mrp;

  @Column(nullable = false)
  private boolean active = true;

  @Column(nullable = false, updatable = false)
  private String comboKey;

  private Instant deletedAt;

  @ManyToMany
  @JoinTable(name = "variant_option_values",
      joinColumns = @JoinColumn(name = "variant_id"),
      inverseJoinColumns = @JoinColumn(name = "option_value_id"))
  private Set<ProductOptionValue> optionValues = new HashSet<>();

  static ProductVariant of(Product product, String sku, BigDecimal price, BigDecimal mrp,
                           Set<ProductOptionValue> values) {
    var variant = new ProductVariant();
    variant.product = product;
    variant.sku = sku.trim();
    variant.optionValues = new HashSet<>(values);
    variant.comboKey = comboKey(values);
    variant.changePrice(price, mrp);
    return variant;
  }

  /** The same for the same set of values, whatever their order. Values must already have an id. */
  static String comboKey(Collection<ProductOptionValue> values) {
    return values.stream().map(ProductOptionValue::getId).sorted().map(String::valueOf)
        .collect(Collectors.joining("-"));
  }

  public void changePrice(BigDecimal newPrice, BigDecimal newMrp) {
    Preconditions.check(newPrice.signum() > 0, "Price must be positive");
    Preconditions.check(newMrp == null || newMrp.compareTo(newPrice) >= 0, "MRP cannot be below the price");
    this.price = MoneyUtils.normalize(newPrice);
    this.mrp = newMrp == null ? null : MoneyUtils.normalize(newMrp);
  }

  public void setActive(boolean active) {
    this.active = active;
  }

  void delete(Instant now) {
    this.active = false;
    this.deletedAt = now;
  }

  /** "L / Red", in option order. Empty for a product without options. */
  public String label() {
    return optionValues.stream()
        .sorted(Comparator.comparingInt(v -> v.getOption().getPosition()))
        .map(ProductOptionValue::getValue)
        .collect(Collectors.joining(" / "));
  }

  public List<Long> optionValueIds() {
    return optionValues.stream().map(ProductOptionValue::getId).sorted().toList();
  }
}
