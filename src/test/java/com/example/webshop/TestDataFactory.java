package com.example.webshop;

import com.example.webshop.document.Cart;
import com.example.webshop.document.Category;
import com.example.webshop.document.Order;
import com.example.webshop.document.Product;
import com.example.webshop.document.User;
import com.example.webshop.enums.Role;
import com.example.webshop.repository.CategoryRepository;
import com.example.webshop.repository.ProductRepository;
import com.example.webshop.repository.UserRepository;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** Creates test data and cleans the database between tests (documents are removed, indexes stay). */
@Component
public class TestDataFactory {

    public static final String PASSWORD = "secret123";

    @Autowired
    private MongoTemplate mongoTemplate;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private ProductRepository productRepository;

    public void cleanDatabase() {
        for (Class<?> type : new Class<?>[]{Order.class, Cart.class, Product.class, Category.class, User.class}) {
            mongoTemplate.remove(new Query(), type);
        }
    }

    public User createUser(String username, Role role) {
        User user = new User();
        user.setFirstName("Test");
        user.setLastName("User");
        user.setUsername(username);
        user.setPassword(PASSWORD);
        user.setRole(role);
        user.setEnabled(true);
        return userRepository.save(user);
    }

    public Category createCategory(String code) {
        Category category = new Category();
        category.setCode(code);
        category.setName("Category " + code);
        category.setActive(true);
        return categoryRepository.save(category);
    }

    public Product createProduct(String code, Category category, String price, int stock) {
        Product product = new Product();
        product.setCode(code);
        product.setName("Product " + code);
        product.setDescription("Description of " + code);
        product.setPrice(new BigDecimal(price));
        product.setStockQuantity(stock);
        product.setCategoryId(new ObjectId(category.getId()));
        product.setActive(true);
        return productRepository.save(product);
    }

    /** Reloads the product, changes it and saves it (keeps the @Version field consistent). */
    public Product updateProduct(String productId, java.util.function.Consumer<Product> change) {
        Product product = productRepository.findById(productId).orElseThrow();
        change.accept(product);
        return productRepository.save(product);
    }

    public int stockOf(String productId) {
        return productRepository.findById(productId).orElseThrow().getStockQuantity();
    }
}
