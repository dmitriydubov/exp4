package com.example.billing.adapter.web;

import java.util.List;
import java.util.function.Function;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Shared HTTP response mapping for idempotent writes (201 Created vs 200 OK) and history lists.
 */
final class IdempotentResponse {

    private IdempotentResponse() {
    }

    static <T> ResponseEntity<T> of(boolean replayed, T body) {
        return ResponseEntity.status(replayed ? HttpStatus.OK : HttpStatus.CREATED).body(body);
    }

    static <T, R> List<R> mapList(List<T> items, Function<T, R> mapper) {
        return items.stream().map(mapper).toList();
    }
}
