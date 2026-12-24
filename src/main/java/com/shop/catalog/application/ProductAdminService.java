package com.shop.catalog.application;

import com.shop.catalog.application.AdminProduct.AdminProductRow;
import com.shop.catalog.application.AdminProduct.AdminVariant;
import com.shop.catalog.application.ProductCommands.AddVariants;
import com.shop.catalog.application.ProductCommands.CreateProduct;
import com.shop.catalog.application.ProductCommands.UpdateProduct;
import com.shop.catalog.application.ProductCommands.UpdateVariant;
import com.shop.catalog.application.port.ProductContentPort;
import com.shop.catalog.application.port.ProductContentPort.Content;
import com.shop.catalog.application.port.ProductImagePort;
import com.shop.catalog.domain.OptionValueSpec;
import com.shop.catalog.domain.Product;
import com.shop.catalog.domain.ProductOption;
import com.shop.catalog.domain.ProductOptionValue;
import com.shop.catalog.domain.ProductVariant;
import com.shop.catalog.infrastructure.CategoryRepository;
import com.shop.catalog.infrastructure.ProductRepository;
import com.shop.catalog.infrastructure.VariantRepository;
import com.shop.common.domain.BaseEntity;
import com.shop.common.exception.BusinessException;
import com.shop.common.exception.DuplicateResourceException;
import com.shop.common.exception.NotFoundException;
import com.shop.common.response.PageResponse;
import com.shop.common.util.Preconditions;
import com.shop.common.util.StringUtils;
import com.shop.inventory.application.port.StockAdminPort;
import com.shop.inventory.application.port.StockQueryPort;
import com.shop.media.application.port.MediaQueryPort;
import com.shop.media.application.port.MediaQueryPort.ImageRef;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ProductAdminService {

  private final ProductRepository products;
  private final VariantRepository variants;
  private final CategoryRepository categories;
  private final ProductContentPort content;
  private final StockAdminPort stockAdmin;
  private final StockQueryPort stock;
  private final MediaQueryPort media;
  private final ProductImagePort changes;
  private final Clock clock;

  /** Product, options, variants and stock rows are created together or not at all. */
  @Transactional
  public AdminProduct create(CreateProduct command) {
    requireUnused(command);
    requireCategory(command.categoryId());
    Product product = Product.of(command.slug(), command.name(), command.categoryId());
    command.options().forEach(o -> product.addOption(o.name(),
        o.values().stream().map(v -> new OptionValueSpec(v.value(), v.swatch())).toList()));
    products.saveAndFlush(product); // variants refer to the ids of the option values

    addVariants(product, command.variants());
    if (command.description() != null || command.attributes() != null) {
      content.save(product.getId(), command.description(), orEmpty(command.attributes()));
    }
    changes.productChanged(product.getId());
    return view(product);
  }

  /** Adds new combinations, such as a size that was not made before. Existing variants stay as they are. */
  @Transactional
  public AdminProduct addVariants(Long id, AddVariants command) {
    products.lockRow(id); // two sellers adding at once wait for each other
    Product product = find(id);
    Preconditions.check(!product.getOptions().isEmpty(),
        "This product has no options such as size or colour, so it can have only one variant");
    Preconditions.check(product.getVariants().size() + command.variants().size() <= ProductCommands.MAX_VARIANTS,
        "A product can have at most %d variants".formatted(ProductCommands.MAX_VARIANTS));
    requireUnusedSkus(command.variants());
    command.options().forEach(o -> {
      ProductOption option = option(product, o.name());
      o.values().forEach(v -> option.addValue(new OptionValueSpec(v.value(), v.swatch())));
    });
    products.flush(); // variants refer to the ids of the option values
    addVariants(product, command.variants());
    changes.productChanged(id);
    return view(product);
  }

  /** Removes the product from the shop for good. Orders that contain it are not affected. */
  @Transactional
  public void delete(Long id) {
    products.lockRow(id);
    find(id).delete(clock.instant());
    stockAdmin.retire(id);
    changes.productChanged(id);
  }

  @Transactional
  public AdminProduct update(Long id, UpdateProduct command) {
    Product product = find(id);
    requireVersion(product, command.version());
    if (command.name() != null) {
      product.rename(command.name());
    }
    if (command.categoryId() != null) {
      requireCategory(command.categoryId());
      product.moveTo(command.categoryId());
    }
    if (command.active() != null) {
      product.setActive(command.active());
    }
    if (command.description() != null || command.attributes() != null) {
      Content old = content.find(id).orElse(new Content(null, Map.of()));
      content.save(id, command.description() != null ? command.description() : old.description(),
          command.attributes() != null ? command.attributes() : orEmpty(old.attributes()));
    }
    changes.productChanged(id);
    return view(product);
  }

  @Transactional
  public AdminVariant updateVariant(Long id, UpdateVariant command) {
    ProductVariant variant = Preconditions.requireFound(
        variants.findById(id).filter(v -> v.getDeletedAt() == null), "Variant", id);
    requireVersion(variant, command.version());
    if (command.price() != null || command.mrp() != null) {
      variant.changePrice(command.price() != null ? command.price() : variant.getPrice(),
          command.mrp() != null ? command.mrp() : variant.getMrp());
    }
    if (command.active() != null) {
      variant.setActive(command.active());
    }
    changes.productChanged(variant.getProduct().getId());
    return view(variant, stock.availableFor(List.of(id)));
  }

  @Transactional(readOnly = true)
  public AdminProduct get(Long id) {
    return view(find(id));
  }

  @Transactional(readOnly = true)
  public PageResponse<AdminProductRow> list(String query, int page, int size) {
    var request = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id"));
    Page<Product> found = StringUtils.isBlank(query)
        ? products.findByDeletedAtIsNull(request) : products.search(likePattern(query), request);
    List<Long> ids = found.map(Product::getId).getContent();
    var images = media.imagesOf(ids);
    Map<Long, List<ProductVariant>> byProduct = variants.findByProducts(ids).stream()
        .collect(Collectors.groupingBy(v -> v.getProduct().getId()));
    var available = stock.availableFor(
        byProduct.values().stream().flatMap(List::stream).map(ProductVariant::getId).toList());
    return PageResponse.from(found.map(p -> row(p, byProduct.getOrDefault(p.getId(), List.of()), available,
        images.getOrDefault(p.getId(), List.of()))));
  }

  static String likePattern(String query) {
    return "%" + query.trim().toLowerCase(Locale.ROOT).replaceAll("([\\\\%_])", "\\\\$1") + "%";
  }

  private void addVariants(Product product, List<ProductCommands.Variant> wanted) {
    List<ProductVariant> created = wanted.stream()
        .map(v -> product.addVariant(v.sku(), v.price(), v.mrp(), pick(product, v))).toList();
    products.flush();
    for (int i = 0; i < created.size(); i++) {
      stockAdmin.create(product.getId(), created.get(i).getId(), wanted.get(i).initialStock());
    }
  }

  private static ProductOption option(Product product, String name) {
    return product.getOptions().stream().filter(o -> o.getName().equalsIgnoreCase(name.trim())).findFirst()
        .orElseThrow(() -> new BusinessException("This product has no option %s".formatted(name)));
  }

  /** Turns {"Size": "L"} into the product's own option values. */
  private static Set<ProductOptionValue> pick(Product product, ProductCommands.Variant wanted) {
    var picked = new HashSet<ProductOptionValue>();
    wanted.values().forEach((optionName, valueName) -> {
      ProductOption option = product.getOptions().stream().filter(o -> o.getName().equalsIgnoreCase(optionName))
          .findFirst().orElseThrow(() -> new BusinessException(
              "Variant %s uses the unknown option %s".formatted(wanted.sku(), optionName)));
      picked.add(option.getValues().stream().filter(v -> v.getValue().equalsIgnoreCase(valueName))
          .findFirst().orElseThrow(() -> new BusinessException(
              "Variant %s uses the unknown value %s".formatted(wanted.sku(), valueName))));
    });
    return picked;
  }

  private void requireUnused(CreateProduct command) {
    if (products.existsBySlugAndDeletedAtIsNull(command.slug())) {
      throw new DuplicateResourceException("slug", command.slug());
    }
    requireUnusedSkus(command.variants());
  }

  private void requireUnusedSkus(List<ProductCommands.Variant> wanted) {
    List<String> skus = wanted.stream().map(v -> v.sku().trim()).toList();
    Preconditions.check(new HashSet<>(skus).size() == skus.size(), "Every variant needs its own SKU");
    variants.findFirstUsedSku(skus).ifPresent(sku -> {
      throw new DuplicateResourceException("sku", sku);
    });
  }

  private void requireCategory(Long categoryId) {
    if (categoryId != null && !categories.existsById(categoryId)) {
      throw new NotFoundException("Category", categoryId);
    }
  }

  /** The seller edited an older copy than the one stored now. */
  private static void requireVersion(BaseEntity entity, Long expected) {
    if (!entity.getVersion().equals(expected)) {
      throw new ObjectOptimisticLockingFailureException(entity.getClass(), entity.getId());
    }
  }

  private Product find(Long id) {
    return Preconditions.requireFound(
        products.findById(id).filter(p -> p.getDeletedAt() == null), "Product", id);
  }

  private AdminProduct view(Product p) {
    var available = stock.availableFor(p.getVariants().stream().map(ProductVariant::getId).toList());
    var text = content.find(p.getId()).orElse(new Content(null, Map.of()));
    return new AdminProduct(p.getId(), p.getSlug(), p.getName(), p.getCategoryId(), p.isActive(), p.getVersion(),
        Options.of(p), p.getVariants().stream().map(v -> view(v, available)).toList(), text.description(),
        orEmpty(text.attributes()), media.imagesOf(List.of(p.getId())).getOrDefault(p.getId(), List.of()));
  }

  private static AdminVariant view(ProductVariant v, Map<Long, Integer> available) {
    return new AdminVariant(v.getId(), v.getSku(), v.label(), v.optionValueIds(), v.getPrice(), v.getMrp(),
        v.isActive(), available.getOrDefault(v.getId(), 0), v.getVersion());
  }

  private static AdminProductRow row(Product p, List<ProductVariant> all, Map<Long, Integer> available,
                                     List<ImageRef> images) {
    List<BigDecimal> prices = all.stream().map(ProductVariant::getPrice).sorted(Comparator.naturalOrder()).toList();
    return new AdminProductRow(p.getId(), p.getSlug(), p.getName(), p.getCategoryId(), p.isActive(), p.getVersion(),
        prices.isEmpty() ? null : prices.getFirst(), prices.isEmpty() ? null : prices.getLast(),
        images.isEmpty() ? null : images.getFirst().url(), all.size(),
        all.stream().mapToInt(v -> available.getOrDefault(v.getId(), 0)).sum());
  }

  private static Map<String, String> orEmpty(Map<String, String> map) {
    return map == null ? Map.of() : map;
  }
}
