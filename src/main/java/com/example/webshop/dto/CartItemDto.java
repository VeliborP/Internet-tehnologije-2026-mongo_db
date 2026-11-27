package com.example.webshop.dto;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/** Cart item for display. Items are identified by productId (a product appears once per cart). */
@Getter
@Setter
public class CartItemDto {

    private String productId;
    private String productCode;
    private String productName;
    private String imageUrl;
    private int quantity;
    private BigDecimal unitPrice;
    private BigDecimal lineTotal;
    private int availableStock;
}
