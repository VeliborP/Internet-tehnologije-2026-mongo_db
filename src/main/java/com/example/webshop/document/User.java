package com.example.webshop.document;

import com.example.webshop.enums.Role;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

@Document(collection = "users")
@Getter
@Setter
@NoArgsConstructor
public class User {

    @Id
    private String id;

    private String firstName;

    private String lastName;

    /** Always stored in lower case. */
    @Indexed(name = "uk_users_username", unique = true)
    private String username;

    /**
     * Stored as plain text in development mode (app.security.password-encoding=plain)
     * or as a BCrypt hash in production mode (bcrypt).
     */
    private String password;

    private Role role = Role.CUSTOMER;

    private boolean enabled = true;

    @CreatedDate
    private LocalDateTime createdAt;

    public String getFullName() {
        return firstName + " " + lastName;
    }
}
