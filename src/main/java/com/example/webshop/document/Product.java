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
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Product document. The category is referenced by its ObjectId (no @DBRef): the catalog
 * resolves category names with one extra query for the whole page instead of one lookup per product.
 */
@Document(collection = "products")
@CompoundIndex(name = "idx_products_active_category_name", def = "{'active': 1, 'categoryId': 1, 'name': 1}")
@CompoundIndex(name = "idx_products_active_featured", def = "{'active': 1, 'featured': 1}")
@Getter
@Setter
@NoArgsConstructor
public class Product {

    @Id
    private String id;

    @Indexed(name = "uk_products_code", unique = true)
    private String code;

    @Indexed(name = "idx_products_name")
    private String name;

    private String description;

    /** Relative path (/uploads/..., /images/...) or absolute URL of the product image. */
    private String image;

    /** Stored as Decimal128 (never as double) to keep monetary values exact. */
    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal price;

    private int stockQuantity;

    @Indexed(name = "idx_products_category")
    private ObjectId categoryId;

    private boolean active = true;

    /** Featured products are highlighted on the home page. */
    private boolean featured;

    @CreatedDate
    private LocalDateTime createdAt;

    @LastModifiedDate
    private LocalDateTime updatedAt;

    /** Optimistic locking: a stale save (e.g. an admin form opened before a sale) is rejected. */
    @Version
    private Long version;
}
