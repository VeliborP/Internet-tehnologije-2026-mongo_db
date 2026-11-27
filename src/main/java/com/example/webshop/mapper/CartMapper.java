package com.example.webshop.mapper;

import com.example.webshop.document.Cart;
import com.example.webshop.document.CartItem;
import com.example.webshop.document.Product;
import com.example.webshop.dto.CartDto;
import com.example.webshop.dto.CartItemDto;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Map;

@Component
public class CartMapper {

    /**
     * @param products products referenced by the cart items, keyed by product id.
     *                 Items whose product no longer exists are skipped.
     */
    public CartDto toDto(Cart cart, Map<String, Product> products) {
        CartDto dto = new CartDto();
        BigDecimal total = BigDecimal.ZERO;
        int quantity = 0;
        for (CartItem item : cart.getItems()) {
            Product product = products.get(item.getProductId().toHexString());
            if (product == null) {
                continue;
            }
            CartItemDto itemDto = new CartItemDto();
            itemDto.setProductId(product.getId());
            itemDto.setProductCode(product.getCode());
            itemDto.setProductName(product.getName());
            itemDto.setImageUrl(MapperUtils.imageOrPlaceholder(product.getImage()));
            itemDto.setQuantity(item.getQuantity());
            itemDto.setUnitPrice(item.getUnitPrice());
            itemDto.setLineTotal(item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity())));
            itemDto.setAvailableStock(product.getStockQuantity());
            dto.getItems().add(itemDto);
            total = total.add(itemDto.getLineTotal());
            quantity += item.getQuantity();
        }
        dto.setTotalAmount(total);
        dto.setTotalQuantity(quantity);
        return dto;
    }
}
