package com.shop.catalog.application;

import com.shop.catalog.application.ProductPage.OptionView;
import com.shop.catalog.application.ProductPage.ValueView;
import com.shop.catalog.domain.Product;
import java.util.List;

final class Options {

  private Options() {
    throw new AssertionError("utility class");
  }

  static List<OptionView> of(Product p) {
    return p.getOptions().stream().map(o -> new OptionView(o.getId(), o.getName(), o.getValues().stream()
        .map(v -> new ValueView(v.getId(), v.getValue(), v.getSwatchHex())).toList())).toList();
  }
}
