package com.example.webshop.service;

import com.example.webshop.MongoTestContainerConfig;
import com.example.webshop.TestDataFactory;
import com.example.webshop.document.Category;
import com.example.webshop.document.Product;
import com.example.webshop.document.User;
import com.example.webshop.dto.OrderDto;
import com.example.webshop.enums.OrderStatus;
import com.example.webshop.enums.Role;
import com.example.webshop.exception.BusinessException;
import com.example.webshop.exception.InsufficientStockException;
import com.example.webshop.exception.ResourceNotFoundException;
import com.example.webshop.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Import(MongoTestContainerConfig.class)
class OrderServiceTest {

    @Autowired
    private OrderService orderService;
    @Autowired
    private CheckoutService checkoutService;
    @Autowired
    private CartService cartService;
    @Autowired
    private ProductService productService;
    @Autowired
    private OrderRepository orderRepository;
    @Autowired
    private TestDataFactory data;

    private User customer;
    private Product first;
    private Product second;

    @BeforeEach
    void setUp() {
        data.cleanDatabase();
        customer = data.createUser("order-customer", Role.CUSTOMER);
        Category category = data.createCategory("ORD");
        first = data.createProduct("ORD-001", category, "100.00", 10);
        second = data.createProduct("ORD-002", category, "49.50", 3);
    }

    @Test
    void placeOrderCreatesOrderDecreasesStockAndEmptiesCart() {
        cartService.addProduct(customer.getId(), first.getId(), 2);
        cartService.addProduct(customer.getId(), second.getId(), 3);

        OrderDto order = checkoutService.confirmOrder(customer.getId());

        assertThat(order.getOrderNumber()).startsWith("ORD-");
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(order.getUsername()).isEqualTo("order-customer");
        assertThat(order.getItems()).hasSize(2);
        assertThat(order.getTotalAmount()).isEqualByComparingTo("348.50");
        assertThat(order.getItems().get(0).getProductCode()).isEqualTo("ORD-001");
        assertThat(order.getItems().get(0).getTotalPrice()).isEqualByComparingTo("200.00");

        assertThat(data.stockOf(first.getId())).isEqualTo(8);
        assertThat(data.stockOf(second.getId())).isZero();
        assertThat(cartService.getCart(customer.getId()).isEmpty()).isTrue();
        assertThat(orderRepository.count()).isEqualTo(1);
    }

    @Test
    void placeOrderFailsForEmptyCart() {
        assertThatThrownBy(() -> orderService.placeOrder(customer.getId()))
                .isInstanceOf(BusinessException.class);
        assertThat(orderRepository.count()).isZero();
    }

    @Test
    void failedOrderIsRolledBackCompletely() {
        cartService.addProduct(customer.getId(), first.getId(), 2);
        cartService.addProduct(customer.getId(), second.getId(), 3);
        // The second product is sold out in the meantime. The stock of the first product is decreased
        // inside the transaction before the failure is detected - the rollback must restore it.
        data.updateProduct(second.getId(), p -> p.setStockQuantity(1));

        assertThatThrownBy(() -> checkoutService.confirmOrder(customer.getId()))
                .isInstanceOf(InsufficientStockException.class);

        assertThat(orderRepository.count()).isZero();
        assertThat(data.stockOf(first.getId())).isEqualTo(10);
        assertThat(data.stockOf(second.getId())).isEqualTo(1);
        assertThat(cartService.countItems(customer.getId())).isEqualTo(5);
    }

    @Test
    void placeOrderFailsWhenPriceChangedAfterReview() {
        cartService.addProduct(customer.getId(), first.getId(), 1);
        data.updateProduct(first.getId(), p -> p.setPrice(new BigDecimal("120.00")));

        assertThatThrownBy(() -> checkoutService.confirmOrder(customer.getId()))
                .isInstanceOf(BusinessException.class);
        assertThat(orderRepository.count()).isZero();
        assertThat(data.stockOf(first.getId())).isEqualTo(10);
    }

    @Test
    void orderKeepsHistoricalDataAfterProductIsChangedOrDeleted() {
        cartService.addProduct(customer.getId(), first.getId(), 1);
        OrderDto order = checkoutService.confirmOrder(customer.getId());

        data.updateProduct(first.getId(), p -> {
            p.setName("Renamed");
            p.setPrice(new BigDecimal("999.00"));
        });
        productService.delete(first.getId());

        OrderDto reloaded = orderService.getForUser(order.getId(), customer.getId());
        assertThat(reloaded.getItems()).hasSize(1);
        assertThat(reloaded.getItems().get(0).getProductCode()).isEqualTo("ORD-001");
        assertThat(reloaded.getItems().get(0).getProductName()).isEqualTo("Product ORD-001");
        assertThat(reloaded.getItems().get(0).getUnitPrice()).isEqualByComparingTo("100.00");
        assertThat(reloaded.getTotalAmount()).isEqualByComparingTo("100.00");
    }

    @Test
    void deletingProductRemovesItFromCarts() {
        cartService.addProduct(customer.getId(), first.getId(), 1);
        cartService.addProduct(customer.getId(), second.getId(), 1);

        productService.delete(first.getId());

        assertThat(cartService.getCart(customer.getId()).getItems()).hasSize(1);
        assertThat(cartService.countItems(customer.getId())).isEqualTo(1);
    }

    @Test
    void userCannotSeeAnotherUsersOrder() {
        User other = data.createUser("order-other", Role.CUSTOMER);
        cartService.addProduct(customer.getId(), first.getId(), 1);
        OrderDto order = checkoutService.confirmOrder(customer.getId());

        assertThat(orderService.getForUser(order.getId(), customer.getId()).getId()).isEqualTo(order.getId());
        assertThatThrownBy(() -> orderService.getForUser(order.getId(), other.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void cancellingOrderRestoresStockAndStatusBecomesFinal() {
        cartService.addProduct(customer.getId(), first.getId(), 4);
        OrderDto order = checkoutService.confirmOrder(customer.getId());
        assertThat(data.stockOf(first.getId())).isEqualTo(6);

        orderService.updateStatus(order.getId(), OrderStatus.CANCELLED);

        assertThat(data.stockOf(first.getId())).isEqualTo(10);
        assertThat(orderService.getById(order.getId()).getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThatThrownBy(() -> orderService.updateStatus(order.getId(), OrderStatus.SHIPPED))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void adminSearchFiltersByStatusUserAndOrderNumber() {
        cartService.addProduct(customer.getId(), first.getId(), 1);
        OrderDto order = checkoutService.confirmOrder(customer.getId());
        var pageable = org.springframework.data.domain.PageRequest.of(0, 10);

        assertThat(orderService.search(order.getOrderNumber().toLowerCase(), "", null, null, pageable)
                .getTotalElements()).isEqualTo(1);
        assertThat(orderService.search("", "order-cust", null, OrderStatus.PENDING, pageable)
                .getTotalElements()).isEqualTo(1);
        assertThat(orderService.search("", "", customer.getId(), OrderStatus.SHIPPED, pageable)
                .getTotalElements()).isZero();
        assertThat(orderService.search("", "nobody", null, null, pageable).getTotalElements()).isZero();
        assertThat(orderService.totalRevenue()).isEqualByComparingTo("100.00");
    }
}
