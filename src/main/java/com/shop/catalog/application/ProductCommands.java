package com.shop.catalog.application;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.shop.catalog.domain.ProductOption;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** What a seller sends to create or change products. */
public final class ProductCommands {

  private static final int MAX_DESCRIPTION = 10_000;
  private static final String MIN_PRICE = "0.01";
  static final int MAX_VARIANTS = 100;
  private static final int MAX_STOCK = 1_000_000;

  private ProductCommands() {
    throw new AssertionError("only holds records");
  }

  public record CreateProduct(
      @NotBlank @Size(max = 160) @Pattern(regexp = "[a-z0-9]+(-[a-z0-9]+)*",
          message = "use lower-case letters, digits and single hyphens") String slug,
      @NotBlank @Size(max = 200) String name,
      Long categoryId,
      @Size(max = 3) List<@NotNull @Valid Option> options,
      @NotEmpty @Size(max = MAX_VARIANTS) List<@NotNull @Valid Variant> variants,
      @Size(max = MAX_DESCRIPTION) String description,
      @Size(max = 50) Map<@NotBlank @Size(max = 60) String, @NotNull @Size(max = 500) String> attributes) {

    public CreateProduct {
      options = options == null ? List.of() : options;
    }
  }

  public record Option(@NotBlank @Size(max = 60) String name,
      @NotEmpty @Size(max = ProductOption.MAX_VALUES) List<@NotNull @Valid OptionValue> values) {}

  /** Written as a plain string, or as an object when it has a colour swatch. */
  public record OptionValue(@NotBlank @Size(max = 60) String value,
      @Pattern(regexp = "#[0-9a-fA-F]{6}", message = "use a colour like #d32f2f") String swatch) {

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public OptionValue(@JsonProperty("value") String value, @JsonProperty("swatch") String swatch) {
      this.value = value;
      this.swatch = swatch;
    }

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    static OptionValue plain(String value) {
      return new OptionValue(value, null);
    }
  }

  /** {@code values} maps each option name to the chosen value. */
  public record Variant(
      @NotBlank @Size(max = 64) String sku,
      @NotNull @DecimalMin(MIN_PRICE) @Digits(integer = 10, fraction = 2) BigDecimal price,
      @DecimalMin(MIN_PRICE) @Digits(integer = 10, fraction = 2) BigDecimal mrp,
      Map<String, String> values,
      @PositiveOrZero @Max(MAX_STOCK) int initialStock) {

    public Variant {
      values = values == null ? Map.of() : values;
    }
  }

  /** {@code options} lists the values that are new, under the names of options the product already has. */
  public record AddVariants(@Size(max = 3) List<@NotNull @Valid Option> options,
      @NotEmpty @Size(max = MAX_VARIANTS) List<@NotNull @Valid Variant> variants) {

    public AddVariants {
      options = options == null ? List.of() : options;
    }
  }

  /** Fields left out stay as they are. */
  public record UpdateProduct(@Pattern(regexp = ".*\\S.*") @Size(max = 200) String name, Long categoryId, Boolean active,
      @Size(max = MAX_DESCRIPTION) String description,
      @Size(max = 50) Map<@NotBlank @Size(max = 60) String, @NotNull @Size(max = 500) String> attributes,
      @NotNull Long version) {}

  /** Fields left out stay as they are. */
  public record UpdateVariant(
      @DecimalMin(MIN_PRICE) @Digits(integer = 10, fraction = 2) BigDecimal price,
      @DecimalMin(MIN_PRICE) @Digits(integer = 10, fraction = 2) BigDecimal mrp,
      Boolean active,
      @NotNull Long version) {}
}
