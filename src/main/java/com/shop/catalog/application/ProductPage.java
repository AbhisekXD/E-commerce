package com.shop.catalog.application;

import com.shop.inventory.application.port.StockStatus;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Everything the product page needs in one answer; the browser then switches variants by itself. */
public record ProductPage(Long id, String slug, String name, Long categoryId, List<OptionView> options,
    List<VariantView> variants, Long defaultVariantId, ContentView content) {

  public record OptionView(Long id, String name, List<ValueView> values) {}

  public record ValueView(Long id, String value, String swatch) {}

  public record VariantView(Long id, String sku, List<Long> optionValueIds, BigDecimal price, BigDecimal mrp,
      StockStatus stock) {}

  /** {@code images} show the product in general, the others belong to one option value such as a colour. */
  public record ContentView(String description, Map<String, String> attributes,
      Map<Long, List<String>> imagesByOptionValue, List<String> images) {}
}
