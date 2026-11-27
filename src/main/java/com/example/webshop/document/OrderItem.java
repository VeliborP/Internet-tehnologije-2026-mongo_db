package com.example.webshop.document;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

import java.math.BigDecimal;

/**
 * Embedded document inside {@link Order}. Product code, name and price are copied, so the order
 * stays correct even if the product is later changed, deactivated or deleted.
 */
@Getter
@Setter
@NoArgsConstructor
public class OrderItem {

    private ObjectId productId;

    private String productCode;

    private String productName;

    private int quantity;

    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal unitPrice;

    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal totalPrice;
}
