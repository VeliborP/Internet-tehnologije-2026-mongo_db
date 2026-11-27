package com.example.webshop.mapper;

import com.example.webshop.document.Order;
import com.example.webshop.document.OrderItem;
import com.example.webshop.document.User;
import com.example.webshop.dto.OrderDto;
import com.example.webshop.dto.OrderItemDto;
import com.example.webshop.util.Ids;
import org.springframework.stereotype.Component;

@Component
public class OrderMapper {

    /**
     * Maps order header data only (used in lists).
     *
     * @param user the order owner, or null if the account no longer exists
     */
    public OrderDto toSummaryDto(Order order, User user) {
        OrderDto dto = new OrderDto();
        dto.setId(order.getId());
        dto.setOrderNumber(order.getOrderNumber());
        dto.setStatus(order.getStatus());
        dto.setCreatedAt(order.getCreatedAt());
        dto.setTotalAmount(order.getTotalAmount());
        dto.setUserId(Ids.toString(order.getUserId()));
        dto.setUsername(user == null ? "—" : user.getUsername());
        dto.setCustomerName(user == null ? "—" : user.getFullName());
        return dto;
    }

    /** Maps the order together with its embedded items (used on detail pages). */
    public OrderDto toDetailDto(Order order, User user) {
        OrderDto dto = toSummaryDto(order, user);
        for (OrderItem item : order.getItems()) {
            OrderItemDto itemDto = new OrderItemDto();
            itemDto.setProductCode(item.getProductCode());
            itemDto.setProductName(item.getProductName());
            itemDto.setQuantity(item.getQuantity());
            itemDto.setUnitPrice(item.getUnitPrice());
            itemDto.setTotalPrice(item.getTotalPrice());
            dto.getItems().add(itemDto);
        }
        return dto;
    }
}
