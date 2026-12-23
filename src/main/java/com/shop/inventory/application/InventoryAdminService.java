package com.shop.inventory.application;

import com.shop.catalog.application.port.CatalogQueryPort;
import com.shop.catalog.application.port.CatalogQueryPort.VariantSnapshot;
import com.shop.common.response.PageResponse;
import com.shop.common.util.SecurityUtils;
import com.shop.inventory.application.port.StockStatus;
import com.shop.inventory.application.port.StockSummaryPort;
import com.shop.inventory.domain.Inventory;
import com.shop.inventory.infrastructure.InventoryRepository;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Stock as the seller sees it: exact counts, with product names. */
@Service
@RequiredArgsConstructor
public class InventoryAdminService implements StockSummaryPort {

  public record StockRow(Long variantId, Long productId, String productName, String label, String sku, int available,
      int reserved, StockStatus status) {}

  private final InventoryRepository inventory;
  private final InventoryService stock;
  private final CatalogQueryPort catalog;

  @Transactional(readOnly = true)
  public PageResponse<StockRow> list(boolean lowStock, int page, int size) {
    Page<Inventory> rows = lowStock
        ? inventory.findUpTo(StockStatus.LOW, PageRequest.of(page, size, Sort.by("available", "id")))
        : inventory.findAll((Pageable) PageRequest.of(page, size, Sort.by("id")));
    var names = catalog.variants(rows.map(Inventory::getVariantId).getContent());
    return PageResponse.from(rows.map(r -> toRow(r, names)));
  }

  @Override
  @Transactional(readOnly = true)
  public long lowStockVariants() {
    return inventory.countByAvailableLessThanEqual(StockStatus.LOW);
  }

  @Transactional
  public StockRow adjust(Long variantId, int delta, String reason) {
    Inventory row = stock.adjust(variantId, delta, reason, SecurityUtils.currentUser().subject());
    return toRow(row, catalog.variants(List.of(variantId)));
  }

  private static StockRow toRow(Inventory r, Map<Long, VariantSnapshot> names) {
    VariantSnapshot v = names.get(r.getVariantId());
    return new StockRow(r.getVariantId(), r.getProductId(), v.productName(), v.label(), v.sku(), r.getAvailable(),
        r.getReserved(), r.status());
  }
}
