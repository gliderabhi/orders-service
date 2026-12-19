package com.sevis.ordersservice.service;

import com.sevis.ordersservice.model.StockOutbox;
import com.sevis.ordersservice.repository.StockOutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class StockClient {

    public static final String UNTRACKED = "UNTRACKED";
    public static final String KEY_PREFIX = "JCP-";

    private static final String DEDUCT_URL = "http://inventory-service/api/inventory/deduct";
    private static final String RESTORE_URL = "http://inventory-service/api/inventory/restore";
    private static final String LEGACY_RESTORE_URL = "http://inventory-service/api/stock/restore";

    private final RestTemplate restTemplate;
    private final StockOutboxRepository outbox;

    public boolean deduct(Long dealerId, String sku, int quantity, String refKey) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sku", sku);
        body.put("quantity", quantity);
        body.put("refKey", refKey);
        body.put("allowUntracked", true);
        try {
            ResponseEntity<Map> res = post(DEDUCT_URL, dealerId, body);
            Object tracked = res.getBody() != null ? res.getBody().get("tracked") : null;
            return !Boolean.FALSE.equals(tracked);
        } catch (HttpStatusCodeException e) {
            if (e.getStatusCode().is4xxClientError()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, reason(e));
            }
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Inventory service failed to reserve stock");
        } catch (RestClientException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Inventory service is unavailable, part not added");
        }
    }

    public void restoreOrQueue(Long dealerId, String sku, int quantity, String refKey) {
        try {
            restore(dealerId, sku, quantity, refKey);
        } catch (Exception e) {
            log.error("Stock restore deferred to outbox sku={} qty={} ref={}: {}", sku, quantity, refKey, e.getMessage());
            queue(dealerId, sku, quantity, refKey, e.getMessage());
        }
    }

    public void restore(Long dealerId, String sku, int quantity, String refKey) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sku", sku);
        body.put("quantity", quantity);
        body.put("refKey", refKey);
        post(RESTORE_URL, dealerId, body);
    }

    public void restoreLegacy(Long dealerId, String partNumber, int quantity) {
        try {
            post(LEGACY_RESTORE_URL, dealerId, java.util.List.of(Map.of("partNumber", partNumber, "quantity", quantity)));
        } catch (Exception e) {
            log.error("Legacy stock restore failed part={} qty={}: {}", partNumber, quantity, e.getMessage());
        }
    }

    private void queue(Long dealerId, String sku, int quantity, String refKey, String error) {
        try {
            StockOutbox row = new StockOutbox();
            row.setDealerId(dealerId);
            row.setOp("RESTORE");
            row.setSku(sku);
            row.setQuantity(quantity);
            row.setRefKey(refKey);
            row.setLastError(error != null && error.length() > 480 ? error.substring(0, 480) : error);
            outbox.save(row);
        } catch (Exception e) {
            log.error("STOCK OUTBOX WRITE FAILED sku={} qty={} ref={}: {}", sku, quantity, refKey, e.getMessage());
        }
    }

    private ResponseEntity<Map> post(String url, Long dealerId, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-User-Id", String.valueOf(dealerId));
        headers.set("X-User-Role", "DEALER");
        headers.set("X-Dealer-Id", String.valueOf(dealerId));
        return restTemplate.postForEntity(url, new HttpEntity<>(body, headers), Map.class);
    }

    private static String reason(HttpStatusCodeException e) {
        String b = e.getResponseBodyAsString();
        if (b == null || b.isBlank()) return e.getStatusText();
        try {
            com.fasterxml.jackson.databind.JsonNode node = new com.fasterxml.jackson.databind.ObjectMapper().readTree(b);
            if (node.hasNonNull("error")) return node.get("error").asText();
        } catch (Exception ignored) {
        }
        return b.length() > 200 ? b.substring(0, 200) : b;
    }
}
