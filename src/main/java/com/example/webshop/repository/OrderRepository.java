package com.example.webshop.repository;

import com.example.webshop.document.Order;
import com.example.webshop.enums.OrderStatus;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface OrderRepository extends MongoRepository<Order, String>, OrderRepositoryCustom {

    boolean existsByOrderNumber(String orderNumber);

    Page<Order> findByUserId(ObjectId userId, Pageable pageable);

    /** Loads an order only if it belongs to the given user (prevents access to other users' orders). */
    Optional<Order> findByIdAndUserId(String id, ObjectId userId);

    List<Order> findTop5ByOrderByCreatedAtDesc();

    long countByStatus(OrderStatus status);
}
