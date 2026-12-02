package com.learn.product.dto;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

// Composed constraint: the price rules live in one place, so POST, PUT and PATCH cannot drift apart.
// Digits matches the NUMERIC(12, 2) column. Null passes, so add @NotNull where a price is required
@DecimalMin("0.01")
@Digits(integer = 10, fraction = 2)
@Constraint(validatedBy = {})
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidPrice {

    String message() default "invalid price";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
