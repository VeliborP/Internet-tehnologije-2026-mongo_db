package com.example.webshop.config;

import com.mongodb.ReadConcern;
import com.mongodb.TransactionOptions;
import com.mongodb.WriteConcern;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.config.EnableMongoAuditing;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * MongoDB specific configuration.
 * <ul>
 *   <li>Auditing fills @CreatedDate / @LastModifiedDate fields.</li>
 *   <li>MongoTransactionManager enables multi-document transactions for methods annotated with
 *       {@code @Transactional}. Transactions require a replica set or a sharded cluster;
 *       a standalone mongod rejects them.</li>
 * </ul>
 * Only operations that change several documents are transactional (order creation, order
 * cancellation, product deletion). Simple reads and single-document writes are not, because
 * single-document operations are already atomic in MongoDB.
 */
@Configuration
@EnableMongoAuditing
@EnableTransactionManagement
public class MongoConfig {

    @Bean
    public MongoTransactionManager transactionManager(MongoDatabaseFactory databaseFactory) {
        TransactionOptions options = TransactionOptions.builder()
                .readConcern(ReadConcern.SNAPSHOT)
                .writeConcern(WriteConcern.MAJORITY)
                .build();
        return new MongoTransactionManager(databaseFactory, options);
    }
}
