package com.example.webshop.document;

import com.example.webshop.enums.OrderStatus;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Order document with embedded order items (historical snapshot of the purchased products). */
@Document(collection = "orders")
@CompoundIndex(name = "idx_orders_user_created", def = "{'userId': 1, 'createdAt': -1}")
@CompoundIndex(name = "idx_orders_status_created", def = "{'status': 1, 'createdAt': -1}")
@Getter
@Setter
@NoArgsConstructor
public class Order {

    @Id
    private String id;

    @Indexed(name = "uk_orders_order_number", unique = true)
    private String orderNumber;

    private ObjectId userId;

    private List<OrderItem> items = new ArrayList<>();

    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal totalAmount = BigDecimal.ZERO;

    private OrderStatus status = OrderStatus.PENDING;

    @CreatedDate
    @Indexed(name = "idx_orders_created")
    private LocalDateTime createdAt;

    @LastModifiedDate
    private LocalDateTime updatedAt;
}
