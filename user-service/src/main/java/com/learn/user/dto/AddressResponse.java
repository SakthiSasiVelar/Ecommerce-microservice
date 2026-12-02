package com.learn.user.dto;

import java.time.Instant;

public record AddressResponse(
        Long id,
        String street,
        String city,
        String postalCode,
        String country,
        Instant createdAt,
        Instant updatedAt) {
}
