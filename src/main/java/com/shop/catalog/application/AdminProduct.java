package com.shop.catalog.application;

import com.shop.catalog.application.ProductPage.OptionView;
import com.shop.media.application.port.MediaQueryPort.ImageRef;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** A product as its seller sees it: inactive parts and exact stock included. */
public record AdminProduct(Long id, String slug, String name, Long categoryId, boolean active, long version,
    List<OptionView> options, List<AdminVariant> variants, String description, Map<String, String> attributes,
    List<ImageRef> images) {

  public record AdminVariant(Long id, String sku, String label, List<Long> optionValueIds, BigDecimal price,
      BigDecimal mrp, boolean active, int stock, long version) {}

  public record AdminProductRow(Long id, String slug, String name, Long categoryId, boolean active, long version,
      BigDecimal minPrice, BigDecimal maxPrice, String imageUrl, int variantCount, int totalStock) {}
}
