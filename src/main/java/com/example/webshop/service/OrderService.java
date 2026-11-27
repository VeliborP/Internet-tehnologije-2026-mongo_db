package com.example.webshop.service;

import com.example.webshop.document.Cart;
import com.example.webshop.document.CartItem;
import com.example.webshop.document.Category;
import com.example.webshop.document.Order;
import com.example.webshop.document.OrderItem;
import com.example.webshop.document.Product;
import com.example.webshop.document.User;
import com.example.webshop.dto.OrderDto;
import com.example.webshop.enums.OrderStatus;
import com.example.webshop.exception.BusinessException;
import com.example.webshop.exception.InsufficientStockException;
import com.example.webshop.exception.ResourceNotFoundException;
import com.example.webshop.mapper.OrderMapper;
import com.example.webshop.repository.CartRepository;
import com.example.webshop.repository.CategoryRepository;
import com.example.webshop.repository.OrderRepository;
import com.example.webshop.repository.ProductRepository;
import com.example.webshop.repository.UserRepository;
import com.example.webshop.util.Ids;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class OrderService {

    private static final String ORDER_NUMBER_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final DateTimeFormatter ORDER_NUMBER_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final int MAX_USERNAME_MATCHES = 200;

    private final OrderRepository orderRepository;
    private final CartRepository cartRepository;
    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;
    private final OrderMapper orderMapper;
    private final SecureRandom random = new SecureRandom();

    /**
     * Creates an order from the user's cart inside ONE MongoDB multi-document transaction:
     * the Order document (with embedded items) is inserted, stock is decreased and the cart is emptied.
     * Any exception aborts the transaction, so none of the changes become visible (rollback).
     * <p>
     * Requires MongoDB running as a replica set or sharded cluster.
     * <p>
     * Concurrency: stock is decreased with an atomic conditional update
     * ({@code stockQuantity >= quantity} + {@code $inc}), so it can never become negative. If two
     * checkouts touch the same product at the same time, MongoDB aborts one of them with a
     * transient "write conflict" error; {@link CheckoutService} retries that transaction.
     * Prices and stock are read from the database - values coming from the browser are never trusted.
     */
    @Transactional
    public OrderDto placeOrder(String userId) {
        ObjectId userObjectId = Ids.require(userId, "user.error.notfound");
        Cart cart = cartRepository.findByUserId(userObjectId)
                .orElseThrow(() -> new BusinessException("checkout.error.empty"));
        if (cart.getItems().isEmpty()) {
            throw new BusinessException("checkout.error.empty");
        }

        Map<String, Product> products = new HashMap<>();
        productRepository.findAllById(cart.getItems().stream()
                        .map(item -> item.getProductId().toHexString())
                        .toList())
                .forEach(product -> products.put(product.getId(), product));
        Set<String> activeCategoryIds = categoryRepository.findByActiveTrueOrderByNameAsc().stream()
                .map(Category::getId)
                .collect(Collectors.toSet());

        Order order = new Order();
        order.setOrderNumber(generateOrderNumber());
        order.setUserId(userObjectId);
        order.setStatus(OrderStatus.PENDING);

        BigDecimal total = BigDecimal.ZERO;
        for (CartItem item : cart.getItems()) {
            Product product = products.get(item.getProductId().toHexString());
            if (product == null) {
                throw new BusinessException("checkout.error.changed");
            }
            if (!product.isActive() || !activeCategoryIds.contains(Ids.toString(product.getCategoryId()))) {
                throw new BusinessException("checkout.error.unavailable", product.getName());
            }
            if (item.getUnitPrice().compareTo(product.getPrice()) != 0) {
                // The customer has not seen the new price yet - send them back to the review page.
                throw new BusinessException("checkout.error.price.changed", product.getName());
            }
            // Atomic "check and decrease": this is the real guard against overselling.
            if (item.getQuantity() > product.getStockQuantity()
                    || !productRepository.decreaseStock(product.getId(), item.getQuantity())) {
                throw new InsufficientStockException(product.getName(), product.getStockQuantity());
            }

            BigDecimal lineTotal = product.getPrice().multiply(BigDecimal.valueOf(item.getQuantity()));
            OrderItem orderItem = new OrderItem();
            orderItem.setProductId(item.getProductId());
            orderItem.setProductCode(product.getCode());
            orderItem.setProductName(product.getName());
            orderItem.setQuantity(item.getQuantity());
            orderItem.setUnitPrice(product.getPrice());
            orderItem.setTotalPrice(lineTotal);
            order.getItems().add(orderItem);
            total = total.add(lineTotal);
        }
        order.setTotalAmount(total);
        Order saved = orderRepository.save(order);

        cart.getItems().clear();
        cartRepository.save(cart);

        return orderMapper.toDetailDto(saved, findUser(userObjectId));
    }

    // ----- Customer -----

    public Page<OrderDto> findForUser(String userId, Pageable pageable) {
        ObjectId userObjectId = Ids.require(userId, "user.error.notfound");
        User user = findUser(userObjectId);
        return orderRepository.findByUserId(userObjectId, pageable)
                .map(order -> orderMapper.toSummaryDto(order, user));
    }

    /** Returns the order only if it belongs to the given user; otherwise it is reported as not found. */
    public OrderDto getForUser(String orderId, String userId) {
        ObjectId userObjectId = Ids.require(userId, "user.error.notfound");
        ObjectId orderObjectId = Ids.require(orderId, "order.error.notfound");
        return orderRepository.findByIdAndUserId(orderObjectId.toHexString(), userObjectId)
                .map(order -> orderMapper.toDetailDto(order, findUser(userObjectId)))
                .orElseThrow(() -> new ResourceNotFoundException("order.error.notfound"));
    }

    // ----- Administration -----

    public Page<OrderDto> search(String orderNumber, String username, String userId, OrderStatus status,
                                 Pageable pageable) {
        Collection<ObjectId> userIds = null;
        if (StringUtils.hasText(userId)) {
            ObjectId requested = Ids.parse(userId);
            userIds = requested == null ? List.of() : List.of(requested);
        }
        if (StringUtils.hasText(username)) {
            // Orders reference users by id, so the username filter is resolved to user ids first.
            List<ObjectId> matching = userRepository
                    .findByUsernameContaining(Pattern.quote(username.trim()), PageRequest.of(0, MAX_USERNAME_MATCHES))
                    .stream()
                    .map(user -> new ObjectId(user.getId()))
                    .toList();
            if (userIds == null) {
                userIds = matching;
            } else {
                Collection<ObjectId> requested = userIds;
                userIds = matching.stream().filter(requested::contains).toList();
            }
        }
        Page<Order> page = orderRepository.search(orderNumber, userIds, status, pageable);
        Map<String, User> users = loadUsers(page.getContent());
        return page.map(order -> orderMapper.toSummaryDto(order, users.get(Ids.toString(order.getUserId()))));
    }

    public OrderDto getById(String orderId) {
        Order order = getDocument(orderId);
        return orderMapper.toDetailDto(order, findUser(order.getUserId()));
    }

    public List<OrderDto> findRecent() {
        List<Order> orders = orderRepository.findTop5ByOrderByCreatedAtDesc();
        Map<String, User> users = loadUsers(orders);
        return orders.stream()
                .map(order -> orderMapper.toSummaryDto(order, users.get(Ids.toString(order.getUserId()))))
                .toList();
    }

    public long count() {
        return orderRepository.count();
    }

    public long countByStatus(OrderStatus status) {
        return orderRepository.countByStatus(status);
    }

    /** Sum of all orders that are not cancelled. */
    public BigDecimal totalRevenue() {
        return orderRepository.sumTotalAmountExcludingStatus(OrderStatus.CANCELLED);
    }

    /**
     * Changes the order status. COMPLETED and CANCELLED are final.
     * Cancelling an order returns the ordered quantities to stock (same transaction).
     */
    @Transactional
    public void updateStatus(String orderId, OrderStatus newStatus) {
        Order order = getDocument(orderId);
        if (order.getStatus() == newStatus) {
            return;
        }
        if (order.getStatus().isFinal()) {
            throw new BusinessException("order.error.status.final");
        }
        if (newStatus == OrderStatus.CANCELLED) {
            order.getItems().forEach(item -> productRepository.increaseStock(item.getProductId(), item.getQuantity()));
        }
        order.setStatus(newStatus);
        orderRepository.save(order);
    }

    private Order getDocument(String orderId) {
        return orderRepository.findById(Ids.require(orderId, "order.error.notfound").toHexString())
                .orElseThrow(() -> new ResourceNotFoundException("order.error.notfound"));
    }

    private User findUser(ObjectId userId) {
        return userId == null ? null : userRepository.findById(userId.toHexString()).orElse(null);
    }

    private Map<String, User> loadUsers(List<Order> orders) {
        Set<String> userIds = orders.stream()
                .map(order -> Ids.toString(order.getUserId()))
                .filter(StringUtils::hasText)
                .collect(Collectors.toSet());
        Map<String, User> users = new HashMap<>();
        if (!userIds.isEmpty()) {
            userRepository.findAllById(userIds).forEach(user -> users.put(user.getId(), user));
        }
        return users;
    }

    private String generateOrderNumber() {
        String datePart = LocalDate.now().format(ORDER_NUMBER_DATE);
        String orderNumber;
        do {
            StringBuilder suffix = new StringBuilder();
            for (int i = 0; i < 6; i++) {
                suffix.append(ORDER_NUMBER_ALPHABET.charAt(random.nextInt(ORDER_NUMBER_ALPHABET.length())));
            }
            orderNumber = "ORD-" + datePart + "-" + suffix;
        } while (orderRepository.existsByOrderNumber(orderNumber));
        return orderNumber;
    }
}
