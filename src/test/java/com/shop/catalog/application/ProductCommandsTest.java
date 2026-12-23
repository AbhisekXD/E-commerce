package com.shop.catalog.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.catalog.application.ProductCommands.CreateProduct;
import com.shop.catalog.application.ProductCommands.OptionValue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ProductCommandsTest {

  @Test
  void optionValuesAreStringsOrObjects() throws Exception {
    var command = new ObjectMapper().readValue("""
        {"slug": "shirt", "name": "Shirt",
         "options": [{"name": "Color", "values": ["Red", {"value": "Blue", "swatch": "#1976d2"}]}],
         "variants": [{"sku": "A", "price": 499}]}""", CreateProduct.class);
    assertThat(command.options().getFirst().values())
        .containsExactly(new OptionValue("Red", null), new OptionValue("Blue", "#1976d2"));
    assertThat(command.variants().getFirst().values()).isEmpty();
  }

  @ParameterizedTest
  @CsvSource({"' Shirt ', %shirt%", "50%, %50\\%%", "a_b, %a\\_b%", "'a\\b', '%a\\\\b%'"})
  void searchTextIsTakenLiterally(String query, String pattern) {
    assertThat(ProductAdminService.likePattern(query)).isEqualTo(pattern);
  }

  @ParameterizedTest
  @CsvSource({"price_asc, PRICE_ASC", "PRICE_DESC, PRICE_DESC", "other, NEWEST"})
  void sortNames(String value, ProductSort expected) {
    assertThat(ProductSort.of(value)).isEqualTo(expected);
  }
}
