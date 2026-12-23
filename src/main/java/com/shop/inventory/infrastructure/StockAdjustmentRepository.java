package com.shop.inventory.infrastructure;

import com.shop.inventory.domain.StockAdjustment;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockAdjustmentRepository extends JpaRepository<StockAdjustment, Long> {}
