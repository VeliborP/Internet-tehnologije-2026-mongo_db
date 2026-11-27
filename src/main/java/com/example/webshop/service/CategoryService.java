package com.example.webshop.service;

import com.example.webshop.document.Category;
import com.example.webshop.dto.CategoryDto;
import com.example.webshop.dto.CategoryForm;
import com.example.webshop.exception.BusinessException;
import com.example.webshop.exception.DuplicateResourceException;
import com.example.webshop.exception.ResourceNotFoundException;
import com.example.webshop.mapper.CategoryMapper;
import com.example.webshop.repository.CategoryRepository;
import com.example.webshop.repository.ProductRepository;
import com.example.webshop.util.Ids;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final CategoryMapper categoryMapper;

    /** Active categories for the public part of the shop. */
    public List<CategoryDto> findActive() {
        return categoryRepository.findByActiveTrueOrderByNameAsc().stream()
                .map(categoryMapper::toDto)
                .toList();
    }

    /** All categories with product counts for the admin part. */
    public List<CategoryDto> findAll() {
        return categoryRepository.findAllByOrderByNameAsc().stream()
                .map(category -> {
                    CategoryDto dto = categoryMapper.toDto(category);
                    dto.setProductCount(productRepository.countByCategoryId(Ids.parse(category.getId())));
                    return dto;
                })
                .toList();
    }

    public long count() {
        return categoryRepository.count();
    }

    public CategoryDto getActive(String id) {
        Category category = getDocument(id);
        if (!category.isActive()) {
            throw new ResourceNotFoundException("category.error.notfound");
        }
        return categoryMapper.toDto(category);
    }

    public CategoryForm getForm(String id) {
        return categoryMapper.toForm(getDocument(id));
    }

    public void create(CategoryForm form) {
        String code = form.getCode().trim();
        if (categoryRepository.existsByCode(code)) {
            throw new DuplicateResourceException("code", "category.error.code.duplicate", code);
        }
        Category category = new Category();
        categoryMapper.applyForm(form, category);
        categoryRepository.save(category);
    }

    public void update(String id, CategoryForm form) {
        Category category = getDocument(id);
        String code = form.getCode().trim();
        if (categoryRepository.existsByCodeAndIdNot(code, category.getId())) {
            throw new DuplicateResourceException("code", "category.error.code.duplicate", code);
        }
        categoryMapper.applyForm(form, category);
        categoryRepository.save(category);
    }

    public boolean toggleActive(String id) {
        Category category = getDocument(id);
        category.setActive(!category.isActive());
        categoryRepository.save(category);
        return category.isActive();
    }

    /** A category can be deleted only when it has no products; otherwise it should be deactivated. */
    public void delete(String id) {
        Category category = getDocument(id);
        if (productRepository.countByCategoryId(Ids.parse(category.getId())) > 0) {
            throw new BusinessException("category.error.has.products", category.getName());
        }
        categoryRepository.delete(category);
    }

    private Category getDocument(String id) {
        return categoryRepository.findById(Ids.require(id, "category.error.notfound").toHexString())
                .orElseThrow(() -> new ResourceNotFoundException("category.error.notfound"));
    }
}
