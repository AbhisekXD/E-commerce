package com.shop.catalog.infrastructure;

import com.shop.catalog.domain.Category;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CategoryRepository extends JpaRepository<Category, Long> {

  List<Category> findAllByOrderByName();

  boolean existsByNameIgnoreCase(String name);
}
