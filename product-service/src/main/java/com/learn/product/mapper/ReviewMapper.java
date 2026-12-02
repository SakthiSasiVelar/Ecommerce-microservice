package com.learn.product.mapper;

import com.learn.product.dto.ReviewResponse;
import com.learn.product.entity.Review;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface ReviewMapper {

    // Reading the id of a lazy proxy does not load the product, Hibernate already knows the id
    @Mapping(target = "productId", source = "product.id")
    ReviewResponse toResponse(Review review);
}
