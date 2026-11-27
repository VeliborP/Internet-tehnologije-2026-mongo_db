package com.example.webshop.repository;

import com.example.webshop.document.Order;
import com.example.webshop.enums.OrderStatus;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.Collection;

public interface OrderRepositoryCustom {

    /**
     * Admin search. All filters are optional.
     *
     * @param userIds allowed order owners; null means "any user"
     */
    Page<Order> search(String orderNumber, Collection<ObjectId> userIds, OrderStatus status, Pageable pageable);

    /** Sum of totalAmount of all orders that do not have the given status. */
    BigDecimal sumTotalAmountExcludingStatus(OrderStatus excluded);
}
