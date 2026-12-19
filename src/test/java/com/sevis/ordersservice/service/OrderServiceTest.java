package com.sevis.ordersservice.service;

import com.sevis.ordersservice.dto.request.OrderItemRequest;
import com.sevis.ordersservice.dto.request.OrderRequest;
import com.sevis.ordersservice.model.Order;
import com.sevis.ordersservice.repository.OrderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock private OrderRepository orderRepository;
    @InjectMocks private OrderService service;

    private Order order(Long id, Long userId) {
        Order o = new Order();
        o.setId(id);
        o.setUserId(userId);
        o.setStatus("PENDING");
        return o;
    }

    private OrderRequest request(Long userId, String status) {
        OrderRequest r = new OrderRequest();
        r.setUserId(userId);
        r.setStatus(status);
        OrderItemRequest item = new OrderItemRequest();
        item.setInventoryItemId(1L);
        item.setQuantity(1);
        item.setUnitPrice(10.0);
        r.setItems(List.of(item));
        return r;
    }

    private static int statusOf(org.junit.jupiter.api.function.Executable call) {
        return assertThrows(ResponseStatusException.class, call).getStatusCode().value();
    }

    @Test
    void listIsScopedToCaller() {
        when(orderRepository.findByUserId(5L)).thenReturn(List.of(order(1L, 5L)));
        assertEquals(1, service.getAll(5L).size());
        verify(orderRepository, never()).findAll();
    }

    @Test
    void adminListsAll() {
        when(orderRepository.findAll()).thenReturn(List.of(order(1L, 5L), order(2L, 6L)));
        assertEquals(2, service.getAll(null).size());
    }

    @Test
    void getByIdOfAnotherUsersOrderIsForbidden() {
        when(orderRepository.findById(1L)).thenReturn(Optional.of(order(1L, 5L)));
        assertEquals(403, statusOf(() -> service.getById(1L, 6L)));
        assertEquals(1L, service.getById(1L, 5L).getId());
    }

    @Test
    void getByUserIdForAnotherUserIsForbidden() {
        assertEquals(403, statusOf(() -> service.getByUserId(5L, 6L)));
        verify(orderRepository, never()).findByUserId(any());
    }

    @Test
    void invalidStatusIsRejectedAndOrderUntouched() {
        assertEquals(400, statusOf(() -> service.updateStatus(1L, "HACKED", 5L)));
        assertEquals(400, statusOf(() -> service.updateStatus(1L, "  ", 5L)));
        assertEquals(400, statusOf(() -> service.updateStatus(1L, null, 5L)));
        verify(orderRepository, never()).save(any());
    }

    @Test
    void validStatusIsNormalizedAndSaved() {
        Order o = order(1L, 5L);
        when(orderRepository.findById(1L)).thenReturn(Optional.of(o));
        when(orderRepository.save(any(Order.class))).thenAnswer(i -> i.getArgument(0));
        assertEquals("SHIPPED", service.updateStatus(1L, "shipped", 5L).getStatus());
    }

    @Test
    void statusUpdateOnAnotherUsersOrderIsForbidden() {
        when(orderRepository.findById(1L)).thenReturn(Optional.of(order(1L, 5L)));
        assertEquals(403, statusOf(() -> service.updateStatus(1L, "SHIPPED", 6L)));
        verify(orderRepository, never()).save(any());
    }

    @Test
    void createForAnotherUserIsForbiddenAndInvalidStatusRejected() {
        assertEquals(403, statusOf(() -> service.create(request(5L, "PENDING"), 6L)));
        assertEquals(400, statusOf(() -> service.create(request(6L, "WHATEVER"), 6L)));
        verify(orderRepository, never()).save(any());
    }

    @Test
    void createDefaultsOwnerToCaller() {
        when(orderRepository.save(any(Order.class))).thenAnswer(i -> i.getArgument(0));
        assertEquals(6L, service.create(request(null, "pending"), 6L).getUserId());
    }
}
