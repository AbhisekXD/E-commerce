package com.shop.catalog.domain;

import com.shop.common.domain.TenantEntity;
import com.shop.common.util.Preconditions;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** A choice the shopper makes, such as Size. */
@Entity
@Table(name = "product_options")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductOption extends TenantEntity {

  public static final int MAX_VALUES = 50;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  private Product product;

  @Column(nullable = false)
  private String name;

  @Column(nullable = false)
  private short position;

  @OneToMany(mappedBy = "option", cascade = CascadeType.ALL, orphanRemoval = true)
  @OrderBy("position")
  private List<ProductOptionValue> values = new ArrayList<>();

  static ProductOption of(Product product, String name, int position, List<OptionValueSpec> specs) {
    Preconditions.check(!specs.isEmpty(), "Option %s needs at least one value".formatted(name));
    var option = new ProductOption();
    option.product = product;
    option.name = name.trim();
    option.position = (short) position;
    specs.forEach(option::addValue);
    return option;
  }

  /** The new value comes after the existing ones. */
  public void addValue(OptionValueSpec spec) {
    Preconditions.check(values.stream().noneMatch(v -> v.getValue().equalsIgnoreCase(spec.value().trim())),
        "%s has the value %s twice".formatted(name, spec.value().trim()));
    Preconditions.check(values.size() < MAX_VALUES, "%s can have at most %d values".formatted(name, MAX_VALUES));
    values.add(ProductOptionValue.of(this, spec, values.size()));
  }
}
