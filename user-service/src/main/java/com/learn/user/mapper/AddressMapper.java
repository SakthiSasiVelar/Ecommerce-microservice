package com.learn.user.mapper;

import com.learn.user.dto.AddressResponse;
import com.learn.user.entity.Address;
import org.mapstruct.Mapper;

// Only entity to response. Creating an Address needs the loaded User, so the service uses the constructor
@Mapper(componentModel = "spring")
public interface AddressMapper {

    AddressResponse toResponse(Address address);
}
