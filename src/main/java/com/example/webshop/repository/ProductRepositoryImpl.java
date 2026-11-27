package com.example.webshop.repository;

import com.example.webshop.document.Cart;
import com.example.webshop.document.Product;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;

import static org.springframework.data.mongodb.core.query.Criteria.where;

@RequiredArgsConstructor
public class ProductRepositoryImpl implements ProductRepositoryCustom {

    private final MongoTemplate mongoTemplate;

    @Override
    public Page<Product> search(boolean onlyActive, Collection<ObjectId> categoryIds, String text, Pageable pageable) {
        List<Criteria> conditions = new ArrayList<>();
        if (onlyActive) {
            conditions.add(where("active").is(true));
        }
        if (categoryIds != null) {
            conditions.add(where("categoryId").in(categoryIds));
        }
        if (StringUtils.hasText(text)) {
            // User input is quoted, so it is always treated as literal text, never as a regular expression.
            String literal = Pattern.quote(text.trim());
            conditions.add(new Criteria().orOperator(
                    where("name").regex(literal, "i"),
                    where("code").regex(literal, "i")));
        }
        Query query = conditions.isEmpty()
                ? new Query()
                : new Query(new Criteria().andOperator(conditions.toArray(new Criteria[0])));

        long total = mongoTemplate.count(query, Product.class);
        List<Product> content = mongoTemplate.find(query.with(pageable), Product.class);
        return new PageImpl<>(content, pageable, total);
    }

    @Override
    public boolean decreaseStock(String productId, int quantity) {
        if (quantity < 1 || !ObjectId.isValid(productId)) {
            return false;
        }
        Query query = new Query(where("_id").is(new ObjectId(productId))
                .and("active").is(true)
                .and("stockQuantity").gte(quantity));
        Update update = new Update()
                .inc("stockQuantity", -quantity)
                .inc("version", 1L)
                .set("updatedAt", LocalDateTime.now());
        return mongoTemplate.updateFirst(query, update, Product.class).getModifiedCount() == 1;
    }

    @Override
    public void increaseStock(ObjectId productId, int quantity) {
        if (productId == null || quantity < 1) {
            return;
        }
        Update update = new Update()
                .inc("stockQuantity", quantity)
                .inc("version", 1L)
                .set("updatedAt", LocalDateTime.now());
        mongoTemplate.updateFirst(new Query(where("_id").is(productId)), update, Product.class);
    }

    @Override
    public void removeFromAllCarts(ObjectId productId) {
        Query query = new Query(where("items.productId").is(productId));
        Update update = new Update()
                .pull("items", new org.bson.Document("productId", productId))
                .inc("version", 1L)
                .set("updatedAt", LocalDateTime.now());
        mongoTemplate.updateMulti(query, update, Cart.class);
    }
}
