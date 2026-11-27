package com.example.webshop.service;

import com.example.webshop.document.User;
import com.example.webshop.dto.PasswordChangeForm;
import com.example.webshop.dto.ProfileForm;
import com.example.webshop.dto.RegistrationForm;
import com.example.webshop.dto.UserDto;
import com.example.webshop.dto.UserForm;
import com.example.webshop.enums.Role;
import com.example.webshop.exception.BusinessException;
import com.example.webshop.exception.DuplicateResourceException;
import com.example.webshop.exception.FieldBusinessException;
import com.example.webshop.exception.ResourceNotFoundException;
import com.example.webshop.mapper.UserMapper;
import com.example.webshop.repository.UserRepository;
import com.example.webshop.util.Ids;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Locale;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserMapper userMapper;

    // ----- Registration and profile -----

    /** Registers a new customer. The role is always CUSTOMER, regardless of the submitted data. */
    public UserDto register(RegistrationForm form) {
        return userMapper.toDto(createUser(form.getFirstName(), form.getLastName(), form.getUsername(),
                form.getPassword(), Role.CUSTOMER, true));
    }

    public UserDto getById(String id) {
        return userMapper.toDto(getDocument(id));
    }

    public ProfileForm getProfileForm(String id) {
        return userMapper.toProfileForm(getDocument(id));
    }

    public void updateProfile(String userId, ProfileForm form) {
        User user = getDocument(userId);
        user.setFirstName(form.getFirstName().trim());
        user.setLastName(form.getLastName().trim());
        userRepository.save(user);
    }

    public void changePassword(String userId, PasswordChangeForm form) {
        User user = getDocument(userId);
        if (!passwordEncoder.matches(form.getCurrentPassword(), user.getPassword())) {
            throw new FieldBusinessException("currentPassword", "profile.error.password.current");
        }
        user.setPassword(passwordEncoder.encode(form.getNewPassword()));
        userRepository.save(user);
    }

    // ----- Administration -----

    public Page<UserDto> search(String query, Pageable pageable) {
        String text = query == null ? "" : query.trim();
        return userRepository.search(Pattern.quote(text), pageable).map(userMapper::toDto);
    }

    public long count() {
        return userRepository.count();
    }

    public UserForm getForm(String id) {
        return userMapper.toForm(getDocument(id));
    }

    public void create(UserForm form) {
        if (!StringUtils.hasText(form.getPassword())) {
            throw new FieldBusinessException("password", "validation.required");
        }
        createUser(form.getFirstName(), form.getLastName(), form.getUsername(), form.getPassword(),
                form.getRole(), form.isEnabled());
    }

    public void update(String id, UserForm form) {
        User user = getDocument(id);
        String username = normalizeUsername(form.getUsername());
        if (userRepository.existsByUsernameAndIdNot(username, user.getId())) {
            throw new DuplicateResourceException("username", "user.error.username.duplicate", username);
        }
        assertNotLastActiveAdmin(user, form.getRole(), form.isEnabled());
        user.setFirstName(form.getFirstName().trim());
        user.setLastName(form.getLastName().trim());
        user.setUsername(username);
        user.setRole(form.getRole());
        user.setEnabled(form.isEnabled());
        if (StringUtils.hasText(form.getPassword())) {
            user.setPassword(passwordEncoder.encode(form.getPassword()));
        }
        saveUnique(user, username);
    }

    public boolean toggleEnabled(String id) {
        User user = getDocument(id);
        boolean newEnabled = !user.isEnabled();
        assertNotLastActiveAdmin(user, user.getRole(), newEnabled);
        user.setEnabled(newEnabled);
        userRepository.save(user);
        return newEnabled;
    }

    /** Prevents removing the last active ADMIN account (by deactivation or role change). */
    private void assertNotLastActiveAdmin(User user, Role newRole, boolean newEnabled) {
        boolean isActiveAdmin = user.getRole() == Role.ADMIN && user.isEnabled();
        boolean staysActiveAdmin = newRole == Role.ADMIN && newEnabled;
        if (isActiveAdmin && !staysActiveAdmin && userRepository.countByRoleAndEnabledTrue(Role.ADMIN) <= 1) {
            throw new BusinessException("user.error.last.admin");
        }
    }

    private User createUser(String firstName, String lastName, String username, String rawPassword,
                            Role role, boolean enabled) {
        String normalizedUsername = normalizeUsername(username);
        if (userRepository.existsByUsername(normalizedUsername)) {
            throw new DuplicateResourceException("username", "user.error.username.duplicate", normalizedUsername);
        }
        User user = new User();
        user.setFirstName(firstName.trim());
        user.setLastName(lastName.trim());
        user.setUsername(normalizedUsername);
        user.setPassword(passwordEncoder.encode(rawPassword));
        user.setRole(role);
        user.setEnabled(enabled);
        return saveUnique(user, normalizedUsername);
    }

    /** The unique index on username is the final guard when two requests use the same username at once. */
    private User saveUnique(User user, String username) {
        try {
            return userRepository.save(user);
        } catch (DuplicateKeyException ex) {
            throw new DuplicateResourceException("username", "user.error.username.duplicate", username);
        }
    }

    /** Usernames are case-insensitive: they are always stored and compared in lower case. */
    private String normalizeUsername(String username) {
        return username.trim().toLowerCase(Locale.ROOT);
    }

    private User getDocument(String id) {
        return userRepository.findById(Ids.require(id, "user.error.notfound").toHexString())
                .orElseThrow(() -> new ResourceNotFoundException("user.error.notfound"));
    }
}
