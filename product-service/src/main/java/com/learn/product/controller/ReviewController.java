package com.learn.product.controller;

import com.learn.product.config.RequestHeaders;
import com.learn.product.dto.PageResponse;
import com.learn.product.dto.ReviewRequest;
import com.learn.product.dto.ReviewResponse;
import com.learn.product.service.ReviewService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

// Create and list are nested under a product. Update and delete use the review's own id
@RestController
public class ReviewController {

    private final ReviewService reviewService;

    public ReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @PostMapping("/products/{productId}/reviews")
    public ResponseEntity<ReviewResponse> create(
            @PathVariable Long productId,
            @RequestHeader(RequestHeaders.USER_ID) Long userId,
            @Valid @RequestBody ReviewRequest request) {
        ReviewResponse created = reviewService.create(productId, userId, request);
        return ResponseEntity.created(URI.create("/reviews/" + created.id())).body(created);
    }

    @GetMapping("/products/{productId}/reviews")
    public PageResponse<ReviewResponse> getByProduct(
            @PathVariable Long productId,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return reviewService.getByProduct(productId, pageable);
    }

    @PutMapping("/reviews/{id}")
    public ReviewResponse update(@PathVariable Long id, @Valid @RequestBody ReviewRequest request) {
        return reviewService.update(id, request);
    }

    @DeleteMapping("/reviews/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        reviewService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
