package com.shop.catalog.domain;

import com.shop.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.sql.Types;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;

@Entity
@Table(name = "product_option_values")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductOptionValue extends TenantEntity {

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  private ProductOption option;

  @Column(name = "value", nullable = false)
  private String value;

  @JdbcTypeCode(Types.CHAR)
  @Column(length = 7)
  private String swatchHex;

  @Column(nullable = false)
  private short position;

  static ProductOptionValue of(ProductOption option, OptionValueSpec spec, int position) {
    var value = new ProductOptionValue();
    value.option = option;
    value.value = spec.value().trim();
    value.swatchHex = spec.swatchHex();
    value.position = (short) position;
    return value;
  }
}
