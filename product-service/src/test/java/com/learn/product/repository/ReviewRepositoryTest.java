package com.learn.product.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.learn.product.TestcontainersConfiguration;
import com.learn.product.config.JpaAuditingConfig;
import com.learn.product.entity.Category;
import com.learn.product.entity.Product;
import com.learn.product.entity.Review;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, JpaAuditingConfig.class})
class ReviewRepositoryTest {

    @Autowired
    private ReviewRepository reviewRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    private Product book;
    private Product pen;

    @BeforeEach
    void createProducts() {
        Category category = categoryRepository.save(new Category("Stationery", null));
        book = productRepository.save(new Product("Notebook", null, new BigDecimal("10.00"), 1, category));
        pen = productRepository.save(new Product("Pen", null, new BigDecimal("2.00"), 1, category));
    }

    @Test
    void findByProductIdReturnsOnlyThatProductsReviews() {
        reviewRepository.save(new Review(book, 1L, 5, "Great"));
        reviewRepository.save(new Review(pen, 1L, 3, "Fine"));

        assertThat(reviewRepository.findByProductId(book.getId(), PageRequest.of(0, 10)).getContent())
                .extracting(Review::getComment)
                .containsExactly("Great");
    }

    // The CHECK constraint guards the rating even if a caller skips the DTO validation
    @Test
    void databaseRejectsRatingOutsideOneToFive() {
        assertThatThrownBy(() -> reviewRepository.saveAndFlush(new Review(book, 1L, 6, null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
