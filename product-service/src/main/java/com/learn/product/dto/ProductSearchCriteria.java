package com.learn.product.dto;

import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;

// Query parameters of GET /products. Every filter is optional
@ValidPriceRange
public record ProductSearchCriteria(
        String name,
        Long categoryId,
        @PositiveOrZero BigDecimal minPrice,
        @PositiveOrZero BigDecimal maxPrice) {

    public boolean hasName() {
        return name != null && !name.isBlank();
    }
}
