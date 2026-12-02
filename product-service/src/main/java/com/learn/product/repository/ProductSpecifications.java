package com.learn.product.repository;

import com.learn.product.entity.Product;
import java.math.BigDecimal;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

// Search, step 3: Specification (Criteria API). Each filter is a small piece,
// and the service combines only the filters the client actually sent
public final class ProductSpecifications {

    private static final String NAME = "name";
    private static final String PRICE = "price";
    private static final String CATEGORY = "category";
    private static final String ID = "id";

    private ProductSpecifications() {
    }

    public static Specification<Product> nameContains(String name) {
        String pattern = "%" + name.toLowerCase(Locale.ROOT) + "%";
        return (root, query, builder) -> builder.like(builder.lower(root.<String>get(NAME)), pattern);
    }

    public static Specification<Product> inCategory(Long categoryId) {
        return (root, query, builder) -> builder.equal(root.get(CATEGORY).get(ID), categoryId);
    }

    public static Specification<Product> priceAtLeast(BigDecimal minPrice) {
        return (root, query, builder) -> builder.greaterThanOrEqualTo(root.<BigDecimal>get(PRICE), minPrice);
    }

    public static Specification<Product> priceAtMost(BigDecimal maxPrice) {
        return (root, query, builder) -> builder.lessThanOrEqualTo(root.<BigDecimal>get(PRICE), maxPrice);
    }
}
