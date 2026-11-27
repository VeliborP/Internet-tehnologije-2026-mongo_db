package com.example.webshop.document;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Shopping cart: one document per user (unique index on userId) with embedded items.
 * The number of distinct items is limited by the service layer, so the document stays
 * far below the 16 MB MongoDB document limit.
 */
@Document(collection = "carts")
@CompoundIndex(name = "idx_carts_item_product", def = "{'items.productId': 1}")
@Getter
@Setter
@NoArgsConstructor
public class Cart {

    @Id
    private String id;

    @Indexed(name = "uk_carts_user", unique = true)
    private ObjectId userId;

    private List<CartItem> items = new ArrayList<>();

    @CreatedDate
    private LocalDateTime createdAt;

    @LastModifiedDate
    private LocalDateTime updatedAt;

    /** Optimistic locking prevents lost updates when the same cart is changed concurrently. */
    @Version
    private Long version;

    public Optional<CartItem> findItem(ObjectId productId) {
        return items.stream().filter(item -> item.getProductId().equals(productId)).findFirst();
    }
}
