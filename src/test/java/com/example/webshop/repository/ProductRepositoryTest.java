package com.example.webshop.repository;

import com.example.webshop.MongoTestContainerConfig;
import com.example.webshop.config.MongoConfig;
import com.example.webshop.document.Category;
import com.example.webshop.document.Product;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.mongo.DataMongoTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataMongoTest
@Import({MongoTestContainerConfig.class, MongoConfig.class})
class ProductRepositoryTest {

    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private CategoryRepository categoryRepository;

    private Category firstCategory;
    private Category secondCategory;

    @BeforeEach
    void setUp() {
        productRepository.deleteAll();
        categoryRepository.deleteAll();
        firstCategory = category("ONE");
        secondCategory = category("TWO");
        product("LAP-001", "Laptop Pro", firstCategory, true, 10);
        product("MOU-001", "Wireless mouse", firstCategory, true, 10);
        product("OLD-001", "Old laptop", firstCategory, false, 10);
        product("TAB-001", "Tablet", secondCategory, true, 10);
    }

    @Test
    void auditingFillsDatesAndVersion() {
        Product product = productRepository.findAll().get(0);

        assertThat(product.getId()).isNotNull();
        assertThat(product.getCreatedAt()).isNotNull();
        assertThat(product.getUpdatedAt()).isNotNull();
        assertThat(product.getVersion()).isZero();
        assertThat(product.getPrice()).isEqualByComparingTo("100.00");
    }

    @Test
    void searchCanBeLimitedToActiveProductsAndCategories() {
        List<ObjectId> onlyFirst = List.of(new ObjectId(firstCategory.getId()));

        assertThat(productRepository.search(true, onlyFirst, "", PageRequest.of(0, 10)).getContent())
                .extracting(Product::getCode).containsExactlyInAnyOrder("LAP-001", "MOU-001");
        assertThat(productRepository.search(false, onlyFirst, "", PageRequest.of(0, 10)).getTotalElements())
                .isEqualTo(3);
        assertThat(productRepository.search(false, null, "", PageRequest.of(0, 10)).getTotalElements())
                .isEqualTo(4);
        assertThat(productRepository.search(true, List.of(), "", PageRequest.of(0, 10)).getTotalElements())
                .isZero();
    }

    @Test
    void searchMatchesNameAndCodeIgnoringCaseAndTreatsInputAsLiteralText() {
        assertThat(productRepository.search(true, null, "LAPTOP", PageRequest.of(0, 10)).getContent())
                .extracting(Product::getCode).containsExactly("LAP-001");
        assertThat(productRepository.search(true, null, "mou-0", PageRequest.of(0, 10)).getContent())
                .extracting(Product::getCode).containsExactly("MOU-001");
        // ".*" is not interpreted as a regular expression
        assertThat(productRepository.search(true, null, ".*", PageRequest.of(0, 10)).getTotalElements()).isZero();
    }

    @Test
    void searchResultsArePaginatedAndSorted() {
        Page<Product> page = productRepository.search(false, null, "", PageRequest.of(0, 3, Sort.by("name")));

        assertThat(page.getContent()).extracting(Product::getName)
                .containsExactly("Laptop Pro", "Old laptop", "Tablet");
        assertThat(page.getTotalPages()).isEqualTo(2);
    }

    @Test
    void productCodeMustBeUnique() {
        Product duplicate = new Product();
        duplicate.setCode("LAP-001");
        duplicate.setName("Duplicate");
        duplicate.setPrice(new BigDecimal("10.00"));
        duplicate.setStockQuantity(1);
        duplicate.setCategoryId(new ObjectId(firstCategory.getId()));

        assertThatThrownBy(() -> productRepository.save(duplicate)).isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void decreaseStockNeverGoesBelowZero() {
        Product product = productRepository.search(true, null, "LAP-001", PageRequest.of(0, 1)).getContent().get(0);

        assertThat(productRepository.decreaseStock(product.getId(), 7)).isTrue();
        assertThat(productRepository.decreaseStock(product.getId(), 4)).isFalse();
        assertThat(productRepository.findById(product.getId()).orElseThrow().getStockQuantity()).isEqualTo(3);
    }

    @Test
    void concurrentStockUpdatesCannotOversell() throws Exception {
        Product product = productRepository.search(true, null, "MOU-001", PageRequest.of(0, 1)).getContent().get(0);
        int buyers = 30;

        ExecutorService executor = Executors.newFixedThreadPool(8);
        try {
            List<Callable<Boolean>> tasks = IntStream.range(0, buyers)
                    .<Callable<Boolean>>mapToObj(i -> () -> productRepository.decreaseStock(product.getId(), 1))
                    .toList();
            long successful = 0;
            for (Future<Boolean> result : executor.invokeAll(tasks)) {
                if (result.get()) {
                    successful++;
                }
            }
            assertThat(successful).isEqualTo(10);
        } finally {
            executor.shutdownNow();
        }
        assertThat(productRepository.findById(product.getId()).orElseThrow().getStockQuantity()).isZero();
    }

    @Test
    void staleProductCannotOverwriteNewerStock() {
        Product stale = productRepository.search(true, null, "TAB-001", PageRequest.of(0, 1)).getContent().get(0);
        productRepository.decreaseStock(stale.getId(), 2);

        stale.setStockQuantity(50);

        assertThatThrownBy(() -> productRepository.save(stale))
                .isInstanceOf(OptimisticLockingFailureException.class);
        assertThat(productRepository.findById(stale.getId()).orElseThrow().getStockQuantity()).isEqualTo(8);
    }

    private Category category(String code) {
        Category category = new Category();
        category.setCode(code);
        category.setName("Category " + code);
        category.setActive(true);
        return categoryRepository.save(category);
    }

    private void product(String code, String name, Category category, boolean active, int stock) {
        Product product = new Product();
        product.setCode(code);
        product.setName(name);
        product.setPrice(new BigDecimal("100.00"));
        product.setStockQuantity(stock);
        product.setCategoryId(new ObjectId(category.getId()));
        product.setActive(active);
        productRepository.save(product);
    }
}
