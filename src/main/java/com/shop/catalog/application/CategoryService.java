package com.shop.catalog.application;

import com.shop.catalog.application.port.ProductImagePort;
import com.shop.catalog.domain.Category;
import com.shop.catalog.infrastructure.CategoryRepository;
import com.shop.catalog.infrastructure.ProductRepository;
import com.shop.common.exception.DuplicateResourceException;
import com.shop.common.util.Preconditions;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CategoryService {

  public record CategoryView(Long id, String name) {}

  private final CategoryRepository categories;
  private final ProductRepository products;
  private final ProductImagePort changes;

  @Transactional(readOnly = true)
  public List<CategoryView> list() {
    return categories.findAllByOrderByName().stream().map(CategoryService::view).toList();
  }

  @Transactional
  public CategoryView create(String name) {
    requireUnused(name);
    return view(categories.save(Category.named(name)));
  }

  @Transactional
  public CategoryView rename(Long id, String name) {
    Category category = find(id);
    if (!category.getName().equalsIgnoreCase(name.trim())) {
      requireUnused(name);
    }
    category.rename(name);
    categories.flush();
    products.findIdsByCategory(id).forEach(changes::productChanged); // search shows the category name
    return view(category);
  }

  @Transactional
  public void delete(Long id) {
    Category category = find(id);
    Preconditions.check(!products.existsByCategoryId(id), "Move the products out of this category first");
    categories.delete(category);
  }

  private Category find(Long id) {
    return Preconditions.requireFound(categories.findById(id), "Category", id);
  }

  private void requireUnused(String name) {
    if (categories.existsByNameIgnoreCase(name.trim())) {
      throw new DuplicateResourceException("Category", name.trim());
    }
  }

  private static CategoryView view(Category c) {
    return new CategoryView(c.getId(), c.getName());
  }
}
