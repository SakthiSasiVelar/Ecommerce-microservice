package com.learn.product.repository;

import com.learn.product.entity.Review;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReviewRepository extends JpaRepository<Review, Long> {

    // Derived query: Spring Data reads "ProductId" as the path review.product.id
    Page<Review> findByProductId(Long productId, Pageable pageable);
}
