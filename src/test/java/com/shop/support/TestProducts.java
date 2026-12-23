package com.shop.support;

import com.shop.catalog.application.AdminProduct;
import com.shop.catalog.application.ProductAdminService;
import com.shop.catalog.application.ProductCommands.CreateProduct;
import com.shop.catalog.application.ProductCommands.Option;
import com.shop.catalog.application.ProductCommands.OptionValue;
import com.shop.catalog.application.ProductCommands.Variant;
import com.shop.common.tenant.TenantContext;
import com.shop.support.TestShops.TestShop;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Ready-made products for integration tests. */
public final class TestProducts {

  private TestProducts() {}

  /** One product without a category, with one size per given stock. Variants come back in the same order. */
  public static AdminProduct withStock(ProductAdminService products, TestShop shop, String slug, int... stock) {
    var sizes = new ArrayList<OptionValue>();
    var variants = new ArrayList<Variant>();
    for (int i = 0; i < stock.length; i++) {
      sizes.add(new OptionValue("S" + i, null));
      variants.add(new Variant(slug + "-" + i, BigDecimal.valueOf(100 + i), null, Map.of("Size", "S" + i), stock[i]));
    }
    var command = new CreateProduct(slug, "Product " + slug, null, List.of(new Option("Size", sizes)), variants, null, null);
    return TenantContext.<AdminProduct, RuntimeException>callAs(shop.id(), () -> products.create(command));
  }
}
