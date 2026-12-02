package com.learn.product.mapper;

import com.learn.product.dto.CategoryRequest;
import com.learn.product.dto.CategoryResponse;
import com.learn.product.entity.Category;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface CategoryMapper {

    CategoryResponse toResponse(Category category);

    Category toEntity(CategoryRequest request);
}
