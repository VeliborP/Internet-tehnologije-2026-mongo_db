package com.example.webshop.repository;

import com.example.webshop.document.Cart;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface CartRepository extends MongoRepository<Cart, String> {

    /** A cart is always looked up by the id of its owner, never by a client supplied cart id. */
    Optional<Cart> findByUserId(ObjectId userId);
}
