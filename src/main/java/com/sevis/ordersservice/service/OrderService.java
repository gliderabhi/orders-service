package com.sevis.ordersservice.service;

import com.sevis.ordersservice.dto.request.OrderRequest;
import com.sevis.ordersservice.dto.response.OrderResponse;
import com.sevis.ordersservice.model.Order;
import com.sevis.ordersservice.model.mapper.OrderMapper;
import com.sevis.ordersservice.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class OrderService {

    public static final Set<String> VALID_STATUSES =
            Set.of("PENDING", "CONFIRMED", "PROCESSING", "SHIPPED", "DELIVERED", "CANCELLED");

    private final OrderRepository orderRepository;

    public List<OrderResponse> getAll(Long ownerId) {
        List<Order> orders = ownerId == null ? orderRepository.findAll() : orderRepository.findByUserId(ownerId);
        return orders.stream().map(OrderMapper::toResponse).collect(Collectors.toList());
    }

    public OrderResponse getById(Long id, Long ownerId) {
        return OrderMapper.toResponse(findOwned(id, ownerId));
    }

    public List<OrderResponse> getByUserId(Long userId, Long ownerId) {
        if (ownerId != null && !ownerId.equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied");
        }
        return orderRepository.findByUserId(userId).stream()
                .map(OrderMapper::toResponse)
                .collect(Collectors.toList());
    }

    public OrderResponse create(OrderRequest request, Long ownerId) {
        if (ownerId != null) {
            if (request.getUserId() != null && !ownerId.equals(request.getUserId())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cannot create an order for another user");
            }
            request.setUserId(ownerId);
        }
        request.setStatus(normalizeStatus(request.getStatus()));
        Order order = OrderMapper.toEntity(request);
        return OrderMapper.toResponse(orderRepository.save(order));
    }

    public OrderResponse updateStatus(Long id, String status, Long ownerId) {
        String normalized = normalizeStatus(status);
        Order order = findOwned(id, ownerId);
        order.setStatus(normalized);
        return OrderMapper.toResponse(orderRepository.save(order));
    }

    static String normalizeStatus(String status) {
        String s = status == null ? "" : status.trim().toUpperCase();
        if (!VALID_STATUSES.contains(s)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid status. Must be one of: " + VALID_STATUSES.stream().sorted().toList());
        }
        return s;
    }

    private Order findOwned(Long id, Long ownerId) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (ownerId != null && !ownerId.equals(order.getUserId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied");
        }
        return order;
    }
}
