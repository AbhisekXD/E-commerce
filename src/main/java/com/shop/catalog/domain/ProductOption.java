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
    for (OptionValueSpec spec : specs) {
      Preconditions.check(option.values.stream().noneMatch(v -> v.getValue().equalsIgnoreCase(spec.value().trim())),
          "%s has the value %s twice".formatted(name, spec.value()));
      option.values.add(ProductOptionValue.of(option, spec, option.values.size()));
    }
    return option;
  }
}
