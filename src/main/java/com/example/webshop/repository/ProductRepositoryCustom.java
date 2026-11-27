package com.example.webshop.repository;

import com.example.webshop.document.Product;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Collection;

/** Product operations that need MongoTemplate (dynamic search, atomic stock updates). */
public interface ProductRepositoryCustom {

    /**
     * Searches products by name or code (case-insensitive "contains").
     *
     * @param onlyActive  when true only active products are returned
     * @param categoryIds allowed categories; null means "any category"
     */
    Page<Product> search(boolean onlyActive, Collection<ObjectId> categoryIds, String text, Pageable pageable);

    /**
     * Atomically decreases the stock of an active product, but only if enough pieces are available.
     * The condition and the update are one MongoDB operation, so stock can never become negative,
     * no matter how many requests run at the same time.
     *
     * @return true if the stock was decreased, false if there was not enough stock
     */
    boolean decreaseStock(String productId, int quantity);

    /** Atomically returns the given quantity to stock (used when an order is cancelled). */
    void increaseStock(ObjectId productId, int quantity);

    /** Removes the product from all carts (used when a product is deleted). */
    void removeFromAllCarts(ObjectId productId);
}
