package com.sevis.ordersservice.controller;

import com.sevis.common.security.Caller;
import com.sevis.ordersservice.dto.request.OrderRequest;
import com.sevis.ordersservice.dto.response.OrderResponse;
import com.sevis.ordersservice.service.OrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    @GetMapping
    public List<OrderResponse> getAll() {
        return orderService.getAll(scoped());
    }

    @GetMapping("/{id}")
    public ResponseEntity<OrderResponse> getById(@PathVariable Long id) {
        return ResponseEntity.ok(orderService.getById(id, scoped()));
    }

    @GetMapping("/user/{userId}")
    public List<OrderResponse> getByUserId(@PathVariable Long userId) {
        return orderService.getByUserId(userId, scoped());
    }

    @PostMapping
    public ResponseEntity<OrderResponse> create(@Valid @RequestBody OrderRequest request) {
        return ResponseEntity.ok(orderService.create(request, scoped()));
    }

    @PutMapping("/{id}/status")
    public ResponseEntity<OrderResponse> updateStatus(@PathVariable Long id, @RequestParam String status) {
        return ResponseEntity.ok(orderService.updateStatus(id, status, scoped()));
    }

    private static Long scoped() {
        Caller caller = Caller.current();
        caller.requireManagement();
        return caller.scope();
    }
}
