package com.shop.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shop.common.exception.BusinessException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class ProductTest {

  private static final BigDecimal PRICE = new BigDecimal("499");

  private final Product shirt = Product.of("shirt", " Shirt ", 3L);
  private ProductOptionValue large;
  private ProductOptionValue medium;
  private ProductOptionValue red;

  @BeforeEach
  void sizeAndColour() {
    var size = shirt.addOption("Size", List.of(new OptionValueSpec("M", null), new OptionValueSpec("L", null)));
    var colour = shirt.addOption("Color", List.of(new OptionValueSpec("Red", "#d32f2f")));
    medium = withId(size.getValues().get(0), 11);
    large = withId(size.getValues().get(1), 12);
    red = withId(colour.getValues().getFirst(), 9);
  }

  private static ProductOptionValue withId(ProductOptionValue value, long id) {
    ReflectionTestUtils.setField(value, "id", id);
    return value;
  }

  @Test
  void variantIsLabelledInOptionOrder() {
    var variant = shirt.addVariant(" TS-L-RED ", PRICE, new BigDecimal("699"), Set.of(red, large));
    assertThat(variant.label()).isEqualTo("L / Red");
    assertThat(variant.getComboKey()).isEqualTo("9-12");
    assertThat(variant.optionValueIds()).containsExactly(9L, 12L);
    assertThat(variant.getSku()).isEqualTo("TS-L-RED");
    assertThat(variant.getPrice()).isEqualByComparingTo("499.00").hasScaleOf(2);
    assertThat(shirt.getName()).isEqualTo("Shirt");
  }

  @Test
  void everyVariantIsOneUniqueCombination() {
    shirt.addVariant("A", PRICE, null, Set.of(red, large));
    assertThatThrownBy(() -> shirt.addVariant("B", PRICE, null, Set.of(large, red)))
        .isInstanceOf(BusinessException.class).hasMessageContaining("repeats");
    assertThatThrownBy(() -> shirt.addVariant("C", PRICE, null, Set.of(large)))
        .isInstanceOf(BusinessException.class).hasMessageContaining("one value for every option");
    assertThatThrownBy(() -> shirt.addVariant("D", PRICE, null, Set.of(large, medium)))
        .isInstanceOf(BusinessException.class).hasMessageContaining("one value for every option");
  }

  @Test
  void newValuesComeLastAndOnlyOnce() {
    var size = shirt.getOptions().getFirst();
    size.addValue(new OptionValueSpec(" XL ", null));
    assertThat(size.getValues()).extracting(ProductOptionValue::getValue).containsExactly("M", "L", "XL");
    assertThat(size.getValues().getLast().getPosition()).isEqualTo((short) 2);
    var again = new OptionValueSpec("xl", null);
    assertThatThrownBy(() -> size.addValue(again)).isInstanceOf(BusinessException.class).hasMessageContaining("twice");
    for (int i = size.getValues().size(); i < ProductOption.MAX_VALUES; i++) {
      size.addValue(new OptionValueSpec("S" + i, null));
    }
    var tooMany = new OptionValueSpec("last", null);
    assertThatThrownBy(() -> size.addValue(tooMany)).hasMessageContaining("at most 50");
  }

  @Test
  void aDeletedProductSellsNothing() {
    var variant = shirt.addVariant("A", PRICE, null, Set.of(red, large));
    shirt.delete(Instant.EPOCH);
    assertThat(shirt.isActive()).isFalse();
    assertThat(shirt.getCategoryId()).isNull();
    assertThat(shirt.getDeletedAt()).isEqualTo(variant.getDeletedAt()).isEqualTo(Instant.EPOCH);
    assertThat(shirt.activeVariants()).isEmpty();
  }

  @Test
  void optionsAndValuesAreListedOnce() {
    assertThatThrownBy(() -> shirt.addOption("size ", List.of(new OptionValueSpec("S", null))))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> shirt.addOption("Fit", List.of()))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> shirt.addOption("Fit", List.of(new OptionValueSpec("Slim", null), new OptionValueSpec("slim ", null))))
        .isInstanceOf(BusinessException.class);
  }

  @Test
  void pricesMustMakeSense() {
    var variant = shirt.addVariant("A", PRICE, null, Set.of(red, large));
    assertThatThrownBy(() -> variant.changePrice(BigDecimal.ZERO, null)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> variant.changePrice(PRICE, BigDecimal.ONE)).isInstanceOf(BusinessException.class);
    assertThat(variant.getPrice()).isEqualByComparingTo(PRICE);
  }

  @Test
  void onlyActiveVariantsAreOffered() {
    shirt.addVariant("A", PRICE, null, Set.of(red, large)).setActive(false);
    var offered = shirt.addVariant("B", PRICE, null, Set.of(red, medium));
    assertThat(shirt.activeVariants()).containsExactly(offered);
  }

  @Test
  void productWithoutOptionsHasOneUnlabelledVariant() {
    var mug = Product.of("mug", "Mug", null);
    assertThat(mug.addVariant("MUG", PRICE, null, Set.of()).label()).isEmpty();
    assertThatThrownBy(() -> mug.addVariant("MUG-2", PRICE, null, Set.of())).isInstanceOf(BusinessException.class);
  }
}
