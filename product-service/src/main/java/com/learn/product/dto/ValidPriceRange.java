package com.learn.product.dto;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

// Custom class level constraint: it compares two fields, which an annotation on one field cannot do
@Constraint(validatedBy = PriceRangeValidator.class)
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidPriceRange {

    String message() default "minPrice must not be greater than maxPrice";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
