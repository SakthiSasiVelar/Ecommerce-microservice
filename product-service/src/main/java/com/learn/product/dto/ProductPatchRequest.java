package com.learn.product.dto;

import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;

// PATCH changes only price and stock. A missing (null) field means "leave it as it is"
public record ProductPatchRequest(
        @ValidPrice BigDecimal price,
        @PositiveOrZero Integer stock) {
}
