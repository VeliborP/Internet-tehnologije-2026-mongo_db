package com.example.webshop.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Runs on startup, before the seed data is inserted:
 * 1. warns clearly when MongoDB is not a replica set (transactions would fail),
 * 2. applies JSON Schema validators, so the database itself rejects invalid data
 *    (for example negative stock), independently of the application code.
 * Indexes are created by Spring Data from the @Indexed / @CompoundIndex annotations
 * (spring.data.mongodb.auto-index-creation=true).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
@Slf4j
public class MongoSchemaInitializer implements ApplicationRunner {

    private final MongoTemplate mongoTemplate;

    @Value("${app.mongodb.schema-validation:true}")
    private boolean schemaValidationEnabled;

    @Override
    public void run(ApplicationArguments args) {
        checkTransactionSupport();
        if (schemaValidationEnabled) {
            applyValidators();
        }
    }

    private void checkTransactionSupport() {
        try {
            Document hello = mongoTemplate.executeCommand(new Document("hello", 1));
            boolean replicaSet = hello.containsKey("setName");
            boolean sharded = "isdbgrid".equals(hello.get("msg"));
            if (!replicaSet && !sharded) {
                log.warn("""

                        ==========================================================================
                        MongoDB is running as a STANDALONE instance.
                        Multi-document transactions are NOT available, so creating orders,
                        cancelling orders and deleting products will fail.
                        Start MongoDB as a replica set (see README.md, "MongoDB replica set").
                        ==========================================================================""");
            }
        } catch (RuntimeException ex) {
            log.warn("Could not determine the MongoDB topology: {}", ex.getMessage());
        }
    }

    private void applyValidators() {
        applyValidator("categories", schema(List.of("code", "name", "active"),
                new Document("code", type("string"))
                        .append("name", type("string"))
                        .append("active", type("bool"))));

        applyValidator("products", schema(List.of("code", "name", "price", "stockQuantity", "categoryId", "active"),
                new Document("code", type("string"))
                        .append("name", type("string"))
                        .append("price", type("decimal").append("minimum", 0))
                        .append("stockQuantity", type("int").append("minimum", 0))
                        .append("categoryId", type("objectId"))
                        .append("active", type("bool"))));

        applyValidator("users", schema(List.of("username", "password", "role", "enabled"),
                new Document("username", type("string"))
                        .append("password", type("string"))
                        .append("role", new Document("enum", List.of("ADMIN", "CUSTOMER")))
                        .append("enabled", type("bool"))));

        Document cartItem = schema(List.of("productId", "quantity", "unitPrice"),
                new Document("productId", type("objectId"))
                        .append("quantity", type("int").append("minimum", 1))
                        .append("unitPrice", type("decimal").append("minimum", 0)));
        applyValidator("carts", schema(List.of("userId", "items"),
                new Document("userId", type("objectId"))
                        .append("items", type("array").append("maxItems", 100).append("items", cartItem))));

        Document orderItem = schema(
                List.of("productId", "productCode", "productName", "quantity", "unitPrice", "totalPrice"),
                new Document("productCode", type("string"))
                        .append("productName", type("string"))
                        .append("quantity", type("int").append("minimum", 1))
                        .append("unitPrice", type("decimal").append("minimum", 0))
                        .append("totalPrice", type("decimal").append("minimum", 0)));
        applyValidator("orders", schema(List.of("orderNumber", "userId", "items", "totalAmount", "status"),
                new Document("orderNumber", type("string"))
                        .append("userId", type("objectId"))
                        .append("items", type("array").append("minItems", 1).append("items", orderItem))
                        .append("totalAmount", type("decimal").append("minimum", 0))
                        .append("status", new Document("enum",
                                List.of("PENDING", "CONFIRMED", "PROCESSING", "SHIPPED", "COMPLETED", "CANCELLED")))));
    }

    private void applyValidator(String collection, Document jsonSchema) {
        try {
            if (!mongoTemplate.collectionExists(collection)) {
                mongoTemplate.createCollection(collection);
            }
            mongoTemplate.executeCommand(new Document("collMod", collection)
                    .append("validator", new Document("$jsonSchema", jsonSchema))
                    .append("validationLevel", "strict")
                    .append("validationAction", "error"));
        } catch (RuntimeException ex) {
            // For example a database user without the collMod privilege: the application still works,
            // only the additional database-level validation is missing.
            log.warn("Could not apply the schema validator to collection '{}': {}", collection, ex.getMessage());
        }
    }

    private static Document schema(List<String> required, Document properties) {
        return new Document("bsonType", "object").append("required", required).append("properties", properties);
    }

    private static Document type(String bsonType) {
        return new Document("bsonType", bsonType);
    }
}
