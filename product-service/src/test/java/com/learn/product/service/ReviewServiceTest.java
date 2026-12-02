package com.learn.product.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.learn.product.dto.ReviewRequest;
import com.learn.product.entity.Category;
import com.learn.product.entity.Product;
import com.learn.product.entity.Review;
import com.learn.product.exception.ResourceNotFoundException;
import com.learn.product.mapper.ReviewMapper;
import com.learn.product.repository.ProductRepository;
import com.learn.product.repository.ReviewRepository;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class ReviewServiceTest {

    @Mock
    private ReviewRepository reviewRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private ReviewMapper reviewMapper;

    @InjectMocks
    private ReviewService reviewService;

    @Test
    void createRejectsUnknownProduct() {
        when(productRepository.findById(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> reviewService.create(5L, 42L, new ReviewRequest(4, "Good")))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Product not found with id 5");
        verify(reviewRepository, never()).save(any());
    }

    @Test
    void listRejectsUnknownProduct() {
        when(productRepository.existsById(5L)).thenReturn(false);

        assertThatThrownBy(() -> reviewService.getByProduct(5L, Pageable.unpaged()))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(reviewRepository, never()).findByProductId(any(), any());
    }

    @Test
    void deleteRemovesTheRow() {
        Product product = new Product("Book", null, new BigDecimal("10.00"), 1, new Category("Books", null));
        Review review = new Review(product, 42L, 5, "Great");
        when(reviewRepository.findById(3L)).thenReturn(Optional.of(review));

        reviewService.delete(3L);

        verify(reviewRepository).delete(review);
    }
}
