package com.learn.product.service;

import com.learn.product.dto.PageResponse;
import com.learn.product.dto.ReviewRequest;
import com.learn.product.dto.ReviewResponse;
import com.learn.product.entity.Product;
import com.learn.product.entity.Review;
import com.learn.product.exception.ResourceNotFoundException;
import com.learn.product.mapper.ReviewMapper;
import com.learn.product.repository.ProductRepository;
import com.learn.product.repository.ReviewRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ReviewService {

    private static final String REVIEW = "Review";
    private static final String PRODUCT = "Product";

    private final ReviewRepository reviewRepository;
    private final ProductRepository productRepository;
    private final ReviewMapper reviewMapper;

    public ReviewService(
            ReviewRepository reviewRepository, ProductRepository productRepository, ReviewMapper reviewMapper) {
        this.reviewRepository = reviewRepository;
        this.productRepository = productRepository;
        this.reviewMapper = reviewMapper;
    }

    @Transactional
    public ReviewResponse create(Long productId, Long userId, ReviewRequest request) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException(PRODUCT, productId));
        Review review = new Review(product, userId, request.rating(), request.comment());
        return reviewMapper.toResponse(reviewRepository.save(review));
    }

    public PageResponse<ReviewResponse> getByProduct(Long productId, Pageable pageable) {
        // existsById runs a JPQL query, so @SQLRestriction applies and a soft-deleted product counts as missing
        if (!productRepository.existsById(productId)) {
            throw new ResourceNotFoundException(PRODUCT, productId);
        }
        Page<Review> reviews = reviewRepository.findByProductId(productId, pageable);
        return PageResponse.from(reviews.map(reviewMapper::toResponse));
    }

    @Transactional
    public ReviewResponse update(Long id, ReviewRequest request) {
        Review review = findOrThrow(id);
        // Dirty checking: no save() call needed
        review.update(request.rating(), request.comment());
        // Flush early so updatedAt is set before the response is built
        reviewRepository.flush();
        return reviewMapper.toResponse(review);
    }

    @Transactional
    public void delete(Long id) {
        // Hard delete, unlike Product: the row is removed
        reviewRepository.delete(findOrThrow(id));
    }

    private Review findOrThrow(Long id) {
        return reviewRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(REVIEW, id));
    }
}
