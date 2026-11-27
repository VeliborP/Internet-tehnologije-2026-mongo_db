package com.example.webshop.document;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

import java.math.BigDecimal;

/** Embedded document inside {@link Cart}. A product appears at most once in a cart. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CartItem {

    private ObjectId productId;

    private int quantity;

    /** Product price at the moment the product was added to the cart. */
    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal unitPrice;
}
