package com.example.webshop.repository;

import com.example.webshop.document.Product;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;

public interface ProductRepository extends MongoRepository<Product, String>, ProductRepositoryCustom {

    boolean existsByCode(String code);

    boolean existsByCodeAndIdNot(String code, String id);

    long countByCategoryId(ObjectId categoryId);

    List<Product> findByActiveTrueAndFeaturedTrueAndCategoryIdIn(Collection<ObjectId> categoryIds, Pageable pageable);

    List<Product> findTop5ByStockQuantityLessThanEqualOrderByStockQuantityAsc(int threshold);
}
