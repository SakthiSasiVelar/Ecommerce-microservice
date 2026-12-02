package com.learn.product.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record ProductResponse(
        Long id,
        String name,
        String description,
        BigDecimal price,
        int stock,
        Long categoryId,
        String categoryName,
        Long version,
        Instant createdAt,
        Instant updatedAt,
        String createdBy) {
}
