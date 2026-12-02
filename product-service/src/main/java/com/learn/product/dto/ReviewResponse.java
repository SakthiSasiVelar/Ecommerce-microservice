package com.learn.product.dto;

import java.time.Instant;

public record ReviewResponse(
        Long id,
        Long productId,
        Long userId,
        int rating,
        String comment,
        Instant createdAt,
        Instant updatedAt,
        String createdBy) {
}
