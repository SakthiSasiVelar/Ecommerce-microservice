package com.learn.product.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

// Used by POST and by PUT, because PUT replaces the whole product
public record ProductRequest(
        @NotBlank @Size(max = 150) String name,
        @Size(max = 1000) String description,
        @NotNull @ValidPrice BigDecimal price,
        @NotNull @PositiveOrZero Integer stock,
        @NotNull Long categoryId) {
}
