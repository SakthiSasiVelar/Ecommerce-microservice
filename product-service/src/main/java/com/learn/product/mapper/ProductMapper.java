package com.learn.product.mapper;

import com.learn.product.dto.ProductResponse;
import com.learn.product.entity.Product;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

// Only entity to response. Creating a Product needs the loaded Category, so the service uses the constructor
@Mapper(componentModel = "spring")
public interface ProductMapper {

    @Mapping(target = "categoryId", source = "category.id")
    @Mapping(target = "categoryName", source = "category.name")
    ProductResponse toResponse(Product product);
}
