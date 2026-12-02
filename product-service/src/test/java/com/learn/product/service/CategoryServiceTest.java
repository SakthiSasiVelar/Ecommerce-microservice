package com.learn.product.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.learn.product.dto.CategoryRequest;
import com.learn.product.dto.CategoryResponse;
import com.learn.product.entity.Category;
import com.learn.product.exception.DuplicateResourceException;
import com.learn.product.exception.ResourceInUseException;
import com.learn.product.exception.ResourceNotFoundException;
import com.learn.product.mapper.CategoryMapper;
import com.learn.product.repository.CategoryRepository;
import com.learn.product.repository.ProductRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private CategoryMapper categoryMapper;

    @InjectMocks
    private CategoryService categoryService;

    @Test
    void createRejectsDuplicateName() {
        when(categoryRepository.existsByNameIgnoreCase("Books")).thenReturn(true);

        assertThatThrownBy(() -> categoryService.create(new CategoryRequest("Books", null)))
                .isInstanceOf(DuplicateResourceException.class);
        verify(categoryRepository, never()).save(any());
    }

    @Test
    void getByIdThrowsWhenMissing() {
        when(categoryRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> categoryService.getById(99L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Category not found with id 99");
    }

    @Test
    void updateChangesTheManagedEntityWithoutCallingSave() {
        Category existing = new Category("Old", "Old description");
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(categoryRepository.existsByNameIgnoreCaseAndIdNot("New", 1L)).thenReturn(false);
        when(categoryMapper.toResponse(existing)).thenReturn(new CategoryResponse(1L, "New", "New description", null, null, null));

        CategoryResponse response = categoryService.update(1L, new CategoryRequest("New", "New description"));

        assertThat(existing.getName()).isEqualTo("New");
        assertThat(response.name()).isEqualTo("New");
        verify(categoryRepository, never()).save(any());
    }

    @Test
    void deleteRejectsCategoryThatStillHasProducts() {
        Category category = new Category("Phones", null);
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(productRepository.existsByCategoryIdIncludingDeleted(1L)).thenReturn(true);

        assertThatThrownBy(() -> categoryService.delete(1L))
                .isInstanceOf(ResourceInUseException.class)
                .hasMessage("Category 1 still has products");
        verify(categoryRepository, never()).delete(category);
    }

    @Test
    void deleteRemovesCategoryWithoutProducts() {
        Category category = new Category("Phones", null);
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(productRepository.existsByCategoryIdIncludingDeleted(1L)).thenReturn(false);

        categoryService.delete(1L);

        verify(categoryRepository).delete(category);
    }
}
