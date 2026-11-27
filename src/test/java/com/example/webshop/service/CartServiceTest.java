package com.example.webshop.service;

import com.example.webshop.MongoTestContainerConfig;
import com.example.webshop.TestDataFactory;
import com.example.webshop.document.Category;
import com.example.webshop.document.Product;
import com.example.webshop.document.User;
import com.example.webshop.dto.CartDto;
import com.example.webshop.dto.CheckoutReview;
import com.example.webshop.enums.Role;
import com.example.webshop.exception.BusinessException;
import com.example.webshop.exception.InsufficientStockException;
import com.example.webshop.exception.ResourceNotFoundException;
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
class CartServiceTest {

    @Autowired
    private CartService cartService;
    @Autowired
    private TestDataFactory data;

    private User customer;
    private Product product;

    @BeforeEach
    void setUp() {
        data.cleanDatabase();
        customer = data.createUser("cart-customer", Role.CUSTOMER);
        Category category = data.createCategory("CART");
        product = data.createProduct("CART-001", category, "250.00", 5);
    }

    @Test
    void addProductCreatesCartItemWithCurrentPrice() {
        cartService.addProduct(customer.getId(), product.getId(), 2);

        CartDto cart = cartService.getCart(customer.getId());
        assertThat(cart.getItems()).hasSize(1);
        assertThat(cart.getItems().get(0).getProductId()).isEqualTo(product.getId());
        assertThat(cart.getItems().get(0).getQuantity()).isEqualTo(2);
        assertThat(cart.getItems().get(0).getUnitPrice()).isEqualByComparingTo("250.00");
        assertThat(cart.getTotalAmount()).isEqualByComparingTo("500.00");
        assertThat(cartService.countItems(customer.getId())).isEqualTo(2);
    }

    @Test
    void addingSameProductAgainIncreasesQuantityInsteadOfCreatingNewItem() {
        cartService.addProduct(customer.getId(), product.getId(), 1);
        cartService.addProduct(customer.getId(), product.getId(), 3);

        CartDto cart = cartService.getCart(customer.getId());
        assertThat(cart.getItems()).hasSize(1);
        assertThat(cart.getItems().get(0).getQuantity()).isEqualTo(4);
    }

    @Test
    void cannotAddMoreThanAvailableStock() {
        cartService.addProduct(customer.getId(), product.getId(), 4);

        assertThatThrownBy(() -> cartService.addProduct(customer.getId(), product.getId(), 2))
                .isInstanceOf(InsufficientStockException.class);
        assertThat(cartService.countItems(customer.getId())).isEqualTo(4);
    }

    @Test
    void quantityMustBeAtLeastOne() {
        assertThatThrownBy(() -> cartService.addProduct(customer.getId(), product.getId(), 0))
                .isInstanceOf(BusinessException.class);

        cartService.addProduct(customer.getId(), product.getId(), 1);
        assertThatThrownBy(() -> cartService.updateQuantity(customer.getId(), product.getId(), 0))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void inactiveOrUnknownProductCannotBeAdded() {
        data.updateProduct(product.getId(), p -> p.setActive(false));

        assertThatThrownBy(() -> cartService.addProduct(customer.getId(), product.getId(), 1))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> cartService.addProduct(customer.getId(), "not-an-object-id", 1))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updateQuantityChecksStock() {
        cartService.addProduct(customer.getId(), product.getId(), 1);

        cartService.updateQuantity(customer.getId(), product.getId(), 5);
        assertThat(cartService.countItems(customer.getId())).isEqualTo(5);

        assertThatThrownBy(() -> cartService.updateQuantity(customer.getId(), product.getId(), 6))
                .isInstanceOf(InsufficientStockException.class);
    }

    @Test
    void removeItemEmptiesCart() {
        cartService.addProduct(customer.getId(), product.getId(), 1);

        cartService.removeItem(customer.getId(), product.getId());

        assertThat(cartService.getCart(customer.getId()).isEmpty()).isTrue();
        assertThat(cartService.countItems(customer.getId())).isZero();
    }

    @Test
    void cartsOfDifferentUsersAreIsolated() {
        User other = data.createUser("cart-other", Role.CUSTOMER);
        cartService.addProduct(customer.getId(), product.getId(), 1);

        assertThat(cartService.getCart(other.getId()).isEmpty()).isTrue();
        assertThatThrownBy(() -> cartService.removeItem(other.getId(), product.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThat(cartService.countItems(customer.getId())).isEqualTo(1);
    }

    @Test
    void checkoutReviewRefreshesPriceAndQuantity() {
        cartService.addProduct(customer.getId(), product.getId(), 4);
        data.updateProduct(product.getId(), p -> {
            p.setPrice(new BigDecimal("300.00"));
            p.setStockQuantity(2);
        });

        CheckoutReview review = cartService.refreshForCheckout(customer.getId());

        assertThat(review.notices()).hasSize(2);
        assertThat(review.cart().getItems().get(0).getQuantity()).isEqualTo(2);
        assertThat(review.cart().getItems().get(0).getUnitPrice()).isEqualByComparingTo("300.00");
        assertThat(review.cart().getTotalAmount()).isEqualByComparingTo("600.00");
    }
}
