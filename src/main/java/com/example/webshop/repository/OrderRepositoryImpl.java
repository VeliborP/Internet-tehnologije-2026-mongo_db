package com.example.webshop.repository;

import com.example.webshop.document.Order;
import com.example.webshop.enums.OrderStatus;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.bson.types.Decimal128;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;

import static org.springframework.data.mongodb.core.query.Criteria.where;

@RequiredArgsConstructor
public class OrderRepositoryImpl implements OrderRepositoryCustom {

    private final MongoTemplate mongoTemplate;

    @Override
    public Page<Order> search(String orderNumber, Collection<ObjectId> userIds, OrderStatus status, Pageable pageable) {
        List<Criteria> conditions = new ArrayList<>();
        if (StringUtils.hasText(orderNumber)) {
            conditions.add(where("orderNumber").regex(Pattern.quote(orderNumber.trim()), "i"));
        }
        if (userIds != null) {
            conditions.add(where("userId").in(userIds));
        }
        if (status != null) {
            conditions.add(where("status").is(status.name()));
        }
        Query query = conditions.isEmpty()
                ? new Query()
                : new Query(new Criteria().andOperator(conditions.toArray(new Criteria[0])));

        long total = mongoTemplate.count(query, Order.class);
        List<Order> content = mongoTemplate.find(query.with(pageable), Order.class);
        return new PageImpl<>(content, pageable, total);
    }

    @Override
    public BigDecimal sumTotalAmountExcludingStatus(OrderStatus excluded) {
        Aggregation aggregation = Aggregation.newAggregation(
                Aggregation.match(where("status").ne(excluded.name())),
                Aggregation.group().sum("totalAmount").as("total"));
        Document result = mongoTemplate.aggregate(aggregation, "orders", Document.class).getUniqueMappedResult();
        if (result == null) {
            return BigDecimal.ZERO;
        }
        Object total = result.get("total");
        if (total instanceof Decimal128 decimal) {
            return decimal.bigDecimalValue();
        }
        if (total instanceof Number number) {
            return new BigDecimal(number.toString());
        }
        return BigDecimal.ZERO;
    }
}
