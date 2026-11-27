package com.example.webshop.service;

import com.example.webshop.document.Category;
import com.example.webshop.document.Product;
import com.example.webshop.dto.ProductDto;
import com.example.webshop.dto.ProductForm;
import com.example.webshop.exception.BusinessException;
import com.example.webshop.exception.DuplicateResourceException;
import com.example.webshop.exception.FieldBusinessException;
import com.example.webshop.exception.ResourceNotFoundException;
import com.example.webshop.mapper.ProductMapper;
import com.example.webshop.repository.CategoryRepository;
import com.example.webshop.repository.ProductRepository;
import com.example.webshop.util.Ids;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ProductService {

    private static final int LOW_STOCK_THRESHOLD = 5;
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt");

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final FileStorageService fileStorageService;
    private final ProductMapper productMapper;

    // ----- Public catalog: only active products in active categories -----

    public Page<ProductDto> searchActive(String categoryId, String query, Pageable pageable) {
        Map<String, Category> activeCategories = toMap(categoryRepository.findByActiveTrueOrderByNameAsc());
        Collection<ObjectId> allowedCategoryIds;
        if (StringUtils.hasText(categoryId)) {
            ObjectId requested = Ids.parse(categoryId);
            allowedCategoryIds = requested != null && activeCategories.containsKey(requested.toHexString())
                    ? List.of(requested)
                    : List.of();
        } else {
            allowedCategoryIds = objectIds(activeCategories);
        }
        return productRepository.search(true, allowedCategoryIds, query, pageable)
                .map(product -> toDto(product, activeCategories));
    }

    public List<ProductDto> findFeatured(int limit) {
        Map<String, Category> activeCategories = toMap(categoryRepository.findByActiveTrueOrderByNameAsc());
        return productRepository.findByActiveTrueAndFeaturedTrueAndCategoryIdIn(
                        objectIds(activeCategories), PageRequest.of(0, limit, NEWEST_FIRST)).stream()
                .map(product -> toDto(product, activeCategories))
                .toList();
    }

    public List<ProductDto> findLatest(int limit) {
        return searchActive(null, "", PageRequest.of(0, limit, NEWEST_FIRST)).getContent();
    }

    /** Returns a product for the public detail page; inactive products are treated as not found. */
    public ProductDto getActive(String id) {
        Product product = getDocument(id);
        Category category = findCategory(product.getCategoryId());
        if (!product.isActive() || category == null || !category.isActive()) {
            throw new ResourceNotFoundException("product.error.notfound");
        }
        return productMapper.toDto(product, category);
    }

    // ----- Administration -----

    public Page<ProductDto> searchAll(String categoryId, String query, Pageable pageable) {
        Collection<ObjectId> categoryIds = null;
        if (StringUtils.hasText(categoryId)) {
            ObjectId requested = Ids.parse(categoryId);
            categoryIds = requested == null ? List.of() : List.of(requested);
        }
        Map<String, Category> categories = toMap(categoryRepository.findAll());
        return productRepository.search(false, categoryIds, query, pageable)
                .map(product -> toDto(product, categories));
    }

    public List<ProductDto> findLowStock() {
        Map<String, Category> categories = toMap(categoryRepository.findAll());
        return productRepository.findTop5ByStockQuantityLessThanEqualOrderByStockQuantityAsc(LOW_STOCK_THRESHOLD)
                .stream()
                .map(product -> toDto(product, categories))
                .toList();
    }

    public long count() {
        return productRepository.count();
    }

    public ProductForm getForm(String id) {
        return productMapper.toForm(getDocument(id));
    }

    public void create(ProductForm form, MultipartFile imageFile) {
        String code = form.getCode().trim();
        if (productRepository.existsByCode(code)) {
            throw new DuplicateResourceException("code", "product.error.code.duplicate", code);
        }
        Product product = new Product();
        productMapper.applyForm(form, product, requireCategoryId(form.getCategoryId()));
        product.setImage(resolveImage(form, imageFile));
        productRepository.save(product);
    }

    /**
     * Updates a product. The form carries the document version it was loaded with: if the product
     * changed in the meantime (for example stock was decreased by an order), the update is rejected
     * instead of silently overwriting the newer stock value.
     */
    public void update(String id, ProductForm form, MultipartFile imageFile) {
        Product product = getDocument(id);
        if (form.getVersion() != null && !form.getVersion().equals(product.getVersion())) {
            throw new BusinessException("error.stale");
        }
        String code = form.getCode().trim();
        if (productRepository.existsByCodeAndIdNot(code, product.getId())) {
            throw new DuplicateResourceException("code", "product.error.code.duplicate", code);
        }
        String previousImage = product.getImage();
        productMapper.applyForm(form, product, requireCategoryId(form.getCategoryId()));
        product.setImage(resolveImage(form, imageFile));
        // save() checks the @Version field again, so a concurrent change between load and save is detected too.
        productRepository.save(product);
        if (previousImage != null && !previousImage.equals(product.getImage())) {
            fileStorageService.deleteIfStored(previousImage);
        }
    }

    public boolean toggleActive(String id) {
        Product product = getDocument(id);
        product.setActive(!product.isActive());
        productRepository.save(product);
        return product.isActive();
    }

    /**
     * Permanently deletes a product and removes it from all carts (one transaction).
     * Orders are not touched: order items keep their own copy of the product code, name and price.
     */
    @Transactional
    public void delete(String id) {
        Product product = getDocument(id);
        productRepository.removeFromAllCarts(new ObjectId(product.getId()));
        productRepository.delete(product);
        fileStorageService.deleteIfStored(product.getImage());
    }

    private String resolveImage(ProductForm form, MultipartFile imageFile) {
        if (imageFile != null && !imageFile.isEmpty()) {
            return fileStorageService.store(imageFile);
        }
        String image = form.getImage() == null ? "" : form.getImage().trim();
        return image.isEmpty() ? null : image;
    }

    private ObjectId requireCategoryId(String categoryId) {
        ObjectId objectId = Ids.parse(categoryId);
        if (objectId == null || !categoryRepository.existsById(objectId.toHexString())) {
            throw new FieldBusinessException("categoryId", "category.error.notfound");
        }
        return objectId;
    }

    private Product getDocument(String id) {
        return productRepository.findById(Ids.require(id, "product.error.notfound").toHexString())
                .orElseThrow(() -> new ResourceNotFoundException("product.error.notfound"));
    }

    private Category findCategory(ObjectId categoryId) {
        return categoryId == null ? null : categoryRepository.findById(categoryId.toHexString()).orElse(null);
    }

    private ProductDto toDto(Product product, Map<String, Category> categories) {
        return productMapper.toDto(product, categories.get(Ids.toString(product.getCategoryId())));
    }

    private static Map<String, Category> toMap(List<Category> categories) {
        Map<String, Category> map = new LinkedHashMap<>();
        categories.forEach(category -> map.put(category.getId(), category));
        return map;
    }

    private static List<ObjectId> objectIds(Map<String, Category> categories) {
        return categories.keySet().stream().map(ObjectId::new).toList();
    }
}
