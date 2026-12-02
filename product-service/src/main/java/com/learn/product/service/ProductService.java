package com.learn.product.service;

import com.learn.product.dto.PageResponse;
import com.learn.product.dto.ProductPatchRequest;
import com.learn.product.dto.ProductRequest;
import com.learn.product.dto.ProductResponse;
import com.learn.product.dto.ProductSearchCriteria;
import com.learn.product.entity.Category;
import com.learn.product.entity.Product;
import com.learn.product.exception.ResourceNotFoundException;
import com.learn.product.mapper.ProductMapper;
import com.learn.product.repository.CategoryRepository;
import com.learn.product.repository.ProductRepository;
import com.learn.product.repository.ProductSpecifications;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ProductService {

    private static final String PRODUCT = "Product";
    private static final String CATEGORY = "Category";

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final ProductMapper productMapper;

    public ProductService(
            ProductRepository productRepository, CategoryRepository categoryRepository, ProductMapper productMapper) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.productMapper = productMapper;
    }

    @Transactional
    public ProductResponse create(ProductRequest request) {
        Category category = findCategoryOrThrow(request.categoryId());
        Product product = new Product(
                request.name(), request.description(), request.price(), request.stock(), category);
        return productMapper.toResponse(productRepository.save(product));
    }

    public ProductResponse getById(Long id) {
        return productMapper.toResponse(findOrThrow(id));
    }

    public PageResponse<ProductResponse> search(ProductSearchCriteria criteria, Pageable pageable) {
        Page<Product> products = productRepository.findAll(toSpecification(criteria), pageable);
        return PageResponse.from(products.map(productMapper::toResponse));
    }

    @Transactional
    public ProductResponse update(Long id, ProductRequest request) {
        Product product = findOrThrow(id);
        Category category = findCategoryOrThrow(request.categoryId());
        // Dirty checking: the managed entity is written on flush, no save() call
        product.update(request.name(), request.description(), request.price(), request.stock(), category);
        return flushAndMap(product);
    }

    @Transactional
    public ProductResponse patch(Long id, ProductPatchRequest request) {
        Product product = findOrThrow(id);
        if (request.price() != null) {
            product.changePrice(request.price());
        }
        if (request.stock() != null) {
            product.changeStock(request.stock());
        }
        return flushAndMap(product);
    }

    @Transactional
    public void delete(Long id) {
        // Soft delete: dirty checking turns this into an UPDATE, the row stays
        findOrThrow(id).markDeleted();
    }

    // Only the filters the client sent become part of the WHERE clause
    private Specification<Product> toSpecification(ProductSearchCriteria criteria) {
        List<Specification<Product>> filters = new ArrayList<>();
        if (criteria.hasName()) {
            filters.add(ProductSpecifications.nameContains(criteria.name()));
        }
        if (criteria.categoryId() != null) {
            filters.add(ProductSpecifications.inCategory(criteria.categoryId()));
        }
        if (criteria.minPrice() != null) {
            filters.add(ProductSpecifications.priceAtLeast(criteria.minPrice()));
        }
        if (criteria.maxPrice() != null) {
            filters.add(ProductSpecifications.priceAtMost(criteria.maxPrice()));
        }
        return Specification.allOf(filters);
    }

    // Flush early so the response shows the incremented version and the new updatedAt
    private ProductResponse flushAndMap(Product product) {
        productRepository.flush();
        return productMapper.toResponse(product);
    }

    private Product findOrThrow(Long id) {
        return productRepository.findWithCategoryById(id)
                .orElseThrow(() -> new ResourceNotFoundException(PRODUCT, id));
    }

    private Category findCategoryOrThrow(Long categoryId) {
        return categoryRepository.findById(categoryId)
                .orElseThrow(() -> new ResourceNotFoundException(CATEGORY, categoryId));
    }
}
