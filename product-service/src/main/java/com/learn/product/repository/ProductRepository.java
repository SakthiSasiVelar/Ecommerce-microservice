package com.learn.product.repository;

import com.learn.product.entity.Product;
import java.math.BigDecimal;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface ProductRepository extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product> {

    // Entity graph: loads the category in the same SELECT with a join, because the response shows its name
    @EntityGraph(attributePaths = "category")
    Optional<Product> findWithCategoryById(Long id);

    // Search, step 3 (the one GET /products uses), see ProductSpecifications.
    // Same entity graph, so one page of products does not run one extra query per category (N+1)
    @Override
    @EntityGraph(attributePaths = "category")
    Page<Product> findAll(Specification<Product> specification, Pageable pageable);

    // Search, step 1: derived query, built from the method name. Every parameter is required
    // and the name grows with every filter. Kept only to compare the three styles in ProductRepositoryTest
    Page<Product> findByNameContainingIgnoreCaseAndCategoryIdAndPriceBetween(
            String name, Long categoryId, BigDecimal minPrice, BigDecimal maxPrice, Pageable pageable);

    // Search, step 2: JPQL. The method name stays readable, but every parameter is still required.
    // Kept only to compare the three styles in ProductRepositoryTest
    @Query("""
            SELECT p FROM Product p
            WHERE LOWER(p.name) LIKE LOWER(CONCAT('%', :name, '%'))
              AND p.category.id = :categoryId
              AND p.price BETWEEN :minPrice AND :maxPrice
            """)
    Page<Product> searchByNameCategoryAndPriceRange(
            String name, Long categoryId, BigDecimal minPrice, BigDecimal maxPrice, Pageable pageable);

    // Native SQL is not changed by @SQLRestriction, so soft-deleted products count too.
    // Their rows still hold the foreign key, so they block deleting the category
    @Query(value = "SELECT EXISTS (SELECT 1 FROM product WHERE category_id = :categoryId)", nativeQuery = true)
    boolean existsByCategoryIdIncludingDeleted(Long categoryId);
}
