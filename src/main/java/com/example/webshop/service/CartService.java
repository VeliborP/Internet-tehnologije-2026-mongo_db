package com.example.webshop.service;

import com.example.webshop.config.Messages;
import com.example.webshop.document.Cart;
import com.example.webshop.document.CartItem;
import com.example.webshop.document.Category;
import com.example.webshop.document.Product;
import com.example.webshop.dto.CartDto;
import com.example.webshop.dto.CheckoutReview;
import com.example.webshop.exception.BusinessException;
import com.example.webshop.exception.InsufficientStockException;
import com.example.webshop.exception.ResourceNotFoundException;
import com.example.webshop.mapper.CartMapper;
import com.example.webshop.repository.CartRepository;
import com.example.webshop.repository.CategoryRepository;
import com.example.webshop.repository.ProductRepository;
import com.example.webshop.util.Ids;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Shopping cart business logic. The cart is one MongoDB document per user with embedded items,
 * so every change is a single-document (atomic) write. Optimistic locking (@Version on Cart)
 * protects against lost updates when the same cart is modified from two requests at once.
 * <p>
 * Every method takes the id of the authenticated user, so a user can never read or modify
 * somebody else's cart.
 */
@Service
@RequiredArgsConstructor
public class CartService {

    /** Upper bound for distinct products in a cart; keeps the cart document small (16 MB limit). */
    public static final int MAX_DISTINCT_ITEMS = 100;

    private final CartRepository cartRepository;
    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final CartMapper cartMapper;
    private final Messages messages;

    public CartDto getCart(String userId) {
        return cartRepository.findByUserId(userObjectId(userId))
                .map(cart -> cartMapper.toDto(cart, loadProducts(cart)))
                .orElseGet(CartDto::empty);
    }

    /** Total quantity of all products in the user's cart (shown in the navigation bar). */
    public long countItems(String userId) {
        ObjectId userObjectId = Ids.parse(userId);
        if (userObjectId == null) {
            return 0;
        }
        return cartRepository.findByUserId(userObjectId)
                .map(cart -> cart.getItems().stream().mapToLong(CartItem::getQuantity).sum())
                .orElse(0L);
    }

    /**
     * Adds a product to the cart. If the product is already in the cart its quantity is increased.
     * The price is always read from the database, never from the client.
     */
    public void addProduct(String userId, String productId, int quantity) {
        if (quantity < 1) {
            throw new BusinessException("cart.error.quantity.min");
        }
        ObjectId productObjectId = Ids.require(productId, "product.error.notfound");
        Product product = productRepository.findById(productObjectId.toHexString())
                .orElseThrow(() -> new ResourceNotFoundException("product.error.notfound"));
        assertPurchasable(product);

        Cart cart = getOrCreateCart(userObjectId(userId));
        CartItem item = cart.findItem(productObjectId).orElse(null);

        long newQuantity = (long) quantity + (item == null ? 0 : item.getQuantity());
        if (newQuantity > product.getStockQuantity()) {
            throw new InsufficientStockException(product.getName(), product.getStockQuantity());
        }
        if (item == null) {
            if (cart.getItems().size() >= MAX_DISTINCT_ITEMS) {
                throw new BusinessException("cart.error.too.many", MAX_DISTINCT_ITEMS);
            }
            cart.getItems().add(new CartItem(productObjectId, (int) newQuantity, product.getPrice()));
        } else {
            item.setQuantity((int) newQuantity);
            item.setUnitPrice(product.getPrice());
        }
        cartRepository.save(cart);
    }

    public void updateQuantity(String userId, String productId, int quantity) {
        if (quantity < 1) {
            throw new BusinessException("cart.error.quantity.min");
        }
        Cart cart = getExistingCart(userId);
        CartItem item = getItem(cart, productId);
        Product product = productRepository.findById(item.getProductId().toHexString())
                .orElseThrow(() -> new ResourceNotFoundException("product.error.notfound"));
        assertPurchasable(product);
        if (quantity > product.getStockQuantity()) {
            throw new InsufficientStockException(product.getName(), product.getStockQuantity());
        }
        item.setQuantity(quantity);
        cartRepository.save(cart);
    }

    public void removeItem(String userId, String productId) {
        Cart cart = getExistingCart(userId);
        cart.getItems().remove(getItem(cart, productId));
        cartRepository.save(cart);
    }

    /**
     * Re-validates the cart against the current database state before checkout:
     * unavailable products are removed, quantities are reduced to the available stock
     * and prices are refreshed. Returns the refreshed cart and notices about the changes.
     */
    public CheckoutReview refreshForCheckout(String userId) {
        Cart cart = cartRepository.findByUserId(userObjectId(userId)).orElse(null);
        if (cart == null || cart.getItems().isEmpty()) {
            return new CheckoutReview(CartDto.empty(), List.of());
        }
        Map<String, Product> products = loadProducts(cart);
        Set<String> activeCategoryIds = categoryRepository.findByActiveTrueOrderByNameAsc().stream()
                .map(Category::getId)
                .collect(Collectors.toSet());

        List<String> notices = new ArrayList<>();
        boolean changed = false;
        for (Iterator<CartItem> iterator = cart.getItems().iterator(); iterator.hasNext(); ) {
            CartItem item = iterator.next();
            Product product = products.get(item.getProductId().toHexString());
            if (product == null) {
                iterator.remove();
                notices.add(messages.get("checkout.notice.removed.unknown"));
                changed = true;
                continue;
            }
            boolean categoryActive = activeCategoryIds.contains(Ids.toString(product.getCategoryId()));
            if (!product.isActive() || !categoryActive || product.getStockQuantity() <= 0) {
                iterator.remove();
                notices.add(messages.get("checkout.notice.removed", product.getName()));
                changed = true;
                continue;
            }
            if (item.getQuantity() > product.getStockQuantity()) {
                item.setQuantity(product.getStockQuantity());
                notices.add(messages.get("checkout.notice.quantity", product.getName(), product.getStockQuantity()));
                changed = true;
            }
            if (item.getUnitPrice().compareTo(product.getPrice()) != 0) {
                item.setUnitPrice(product.getPrice());
                notices.add(messages.get("checkout.notice.price", product.getName()));
                changed = true;
            }
        }
        if (changed) {
            cart = cartRepository.save(cart);
        }
        return new CheckoutReview(cartMapper.toDto(cart, products), notices);
    }

    private void assertPurchasable(Product product) {
        boolean categoryActive = product.getCategoryId() != null
                && categoryRepository.findById(product.getCategoryId().toHexString())
                .map(Category::isActive)
                .orElse(false);
        if (!product.isActive() || !categoryActive) {
            throw new BusinessException("cart.error.product.inactive", product.getName());
        }
    }

    private Map<String, Product> loadProducts(Cart cart) {
        List<String> productIds = cart.getItems().stream()
                .map(item -> item.getProductId().toHexString())
                .toList();
        Map<String, Product> products = new HashMap<>();
        if (!productIds.isEmpty()) {
            productRepository.findAllById(productIds).forEach(product -> products.put(product.getId(), product));
        }
        return products;
    }

    private Cart getExistingCart(String userId) {
        return cartRepository.findByUserId(userObjectId(userId))
                .orElseThrow(() -> new ResourceNotFoundException("cart.error.item.notfound"));
    }

    private CartItem getItem(Cart cart, String productId) {
        return cart.findItem(Ids.require(productId, "cart.error.item.notfound"))
                .orElseThrow(() -> new ResourceNotFoundException("cart.error.item.notfound"));
    }

    /** Every user has exactly one cart; it is created on first use (unique index on userId). */
    private Cart getOrCreateCart(ObjectId userId) {
        return cartRepository.findByUserId(userId).orElseGet(() -> {
            Cart cart = new Cart();
            cart.setUserId(userId);
            try {
                return cartRepository.save(cart);
            } catch (DuplicateKeyException ex) {
                // Another request created the cart at the same moment.
                return cartRepository.findByUserId(userId).orElseThrow(() -> ex);
            }
        });
    }

    private ObjectId userObjectId(String userId) {
        return Ids.require(userId, "user.error.notfound");
    }
}
