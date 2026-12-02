package com.learn.product.dto;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class PriceRangeValidator implements ConstraintValidator<ValidPriceRange, ProductSearchCriteria> {

    @Override
    public boolean isValid(ProductSearchCriteria criteria, ConstraintValidatorContext context) {
        // An open range, with one or both bounds missing, is valid
        if (criteria == null || criteria.minPrice() == null || criteria.maxPrice() == null) {
            return true;
        }
        return criteria.minPrice().compareTo(criteria.maxPrice()) <= 0;
    }
}
