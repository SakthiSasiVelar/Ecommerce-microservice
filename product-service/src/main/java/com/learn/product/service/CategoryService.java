package com.learn.product.service;

import com.learn.product.dto.CategoryRequest;
import com.learn.product.dto.CategoryResponse;
import com.learn.product.dto.PageResponse;
import com.learn.product.entity.Category;
import com.learn.product.exception.DuplicateResourceException;
import com.learn.product.exception.ResourceInUseException;
import com.learn.product.exception.ResourceNotFoundException;
import com.learn.product.mapper.CategoryMapper;
import com.learn.product.repository.CategoryRepository;
import com.learn.product.repository.ProductRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CategoryService {

    private static final String RESOURCE_NAME = "Category";

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final CategoryMapper categoryMapper;

    public CategoryService(
            CategoryRepository categoryRepository, ProductRepository productRepository, CategoryMapper categoryMapper) {
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
        this.categoryMapper = categoryMapper;
    }

    @Transactional
    public CategoryResponse create(CategoryRequest request) {
        if (categoryRepository.existsByNameIgnoreCase(request.name())) {
            throw duplicateName(request.name());
        }
        Category saved = categoryRepository.save(categoryMapper.toEntity(request));
        return categoryMapper.toResponse(saved);
    }

    public CategoryResponse getById(Long id) {
        return categoryMapper.toResponse(findOrThrow(id));
    }

    public PageResponse<CategoryResponse> getAll(Pageable pageable) {
        return PageResponse.from(categoryRepository.findAll(pageable).map(categoryMapper::toResponse));
    }

    @Transactional
    public CategoryResponse update(Long id, CategoryRequest request) {
        Category category = findOrThrow(id);
        if (categoryRepository.existsByNameIgnoreCaseAndIdNot(request.name(), id)) {
            throw duplicateName(request.name());
        }
        // Dirty checking: no save() call needed, Hibernate flushes the change on commit
        category.update(request.name(), request.description());
        // Flush early so updatedAt is set before the response is built
        categoryRepository.flush();
        return categoryMapper.toResponse(category);
    }

    @Transactional
    public void delete(Long id) {
        Category category = findOrThrow(id);
        // Checked here for a clear 409 message. The foreign key on product.category_id is the real guard
        if (productRepository.existsByCategoryIdIncludingDeleted(id)) {
            throw new ResourceInUseException("Category " + id + " still has products");
        }
        categoryRepository.delete(category);
    }

    private Category findOrThrow(Long id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(RESOURCE_NAME, id));
    }

    private DuplicateResourceException duplicateName(String name) {
        return new DuplicateResourceException("Category already exists with name " + name);
    }
}
