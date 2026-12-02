package com.learn.product.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.learn.product.dto.ProductPatchRequest;
import com.learn.product.dto.ProductRequest;
import com.learn.product.entity.Category;
import com.learn.product.entity.Product;
import com.learn.product.exception.ResourceNotFoundException;
import com.learn.product.mapper.ProductMapper;
import com.learn.product.repository.CategoryRepository;
import com.learn.product.repository.ProductRepository;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private ProductMapper productMapper;

    @InjectMocks
    private ProductService productService;

    @Test
    void createRejectsUnknownCategory() {
        when(categoryRepository.findById(9L)).thenReturn(Optional.empty());
        ProductRequest request = new ProductRequest("Phone", null, new BigDecimal("10.00"), 1, 9L);

        assertThatThrownBy(() -> productService.create(request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Category not found with id 9");
        verify(productRepository, never()).save(any());
    }

    @Test
    void patchChangesOnlyTheFieldsThatWereSent() {
        Product product = sampleProduct();
        when(productRepository.findWithCategoryById(1L)).thenReturn(Optional.of(product));

        productService.patch(1L, new ProductPatchRequest(null, 2));

        assertThat(product.getStock()).isEqualTo(2);
        assertThat(product.getPrice()).isEqualByComparingTo("100.00");
    }

    @Test
    void deleteFlagsTheProductInsteadOfRemovingTheRow() {
        Product product = sampleProduct();
        when(productRepository.findWithCategoryById(1L)).thenReturn(Optional.of(product));

        productService.delete(1L);

        assertThat(product.isDeleted()).isTrue();
        verify(productRepository, never()).delete(any(Product.class));
    }

    @Test
    void getByIdThrowsWhenMissing() {
        when(productRepository.findWithCategoryById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.getById(99L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Product not found with id 99");
    }

    private static Product sampleProduct() {
        return new Product("Phone", "A phone", new BigDecimal("100.00"), 5, new Category("Phones", null));
    }
}
