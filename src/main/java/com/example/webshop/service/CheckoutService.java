package com.example.webshop.service;

import com.example.webshop.dto.OrderDto;
import com.example.webshop.exception.BusinessException;
import com.mongodb.MongoException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Entry point for confirming an order. It is deliberately NOT transactional: it runs the
 * transactional {@link OrderService#placeOrder(String)} and repeats the whole transaction when
 * MongoDB reports a transient error (for example a write conflict caused by another checkout
 * that changed the stock of the same product at the same moment).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CheckoutService {

    private static final int MAX_ATTEMPTS = 3;

    private final OrderService orderService;

    public OrderDto confirmOrder(String userId) {
        for (int attempt = 1; ; attempt++) {
            try {
                return orderService.placeOrder(userId);
            } catch (BusinessException ex) {
                // Business rule violations (no stock, price changed, ...) are final - no retry.
                throw ex;
            } catch (RuntimeException ex) {
                if (attempt >= MAX_ATTEMPTS || !isTransientTransactionError(ex)) {
                    throw ex;
                }
                log.info("Transient transaction error while placing an order, retrying (attempt {})", attempt + 1);
            }
        }
    }

    private boolean isTransientTransactionError(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof MongoException mongoException
                    && mongoException.hasErrorLabel(MongoException.TRANSIENT_TRANSACTION_ERROR_LABEL)) {
                return true;
            }
            if (cause.getCause() == cause) {
                break;
            }
        }
        return false;
    }
}
