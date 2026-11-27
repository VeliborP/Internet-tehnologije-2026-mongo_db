package com.example.webshop.repository;

import com.example.webshop.document.User;
import com.example.webshop.enums.Role;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends MongoRepository<User, String> {

    Optional<User> findByUsername(String username);

    boolean existsByUsername(String username);

    boolean existsByUsernameAndIdNot(String username, String id);

    long countByRoleAndEnabledTrue(Role role);

    /** Case-insensitive search by username, first name or last name. The argument must be a quoted regex literal. */
    @Query("{ '$or': [ { 'username': { '$regex': ?0, '$options': 'i' } }, "
            + "{ 'firstName': { '$regex': ?0, '$options': 'i' } }, "
            + "{ 'lastName': { '$regex': ?0, '$options': 'i' } } ] }")
    Page<User> search(String quotedText, Pageable pageable);

    @Query("{ 'username': { '$regex': ?0, '$options': 'i' } }")
    List<User> findByUsernameContaining(String quotedText, Pageable pageable);
}
