package com.learn.user.service;

import com.learn.user.dto.AddressRequest;
import com.learn.user.dto.AddressResponse;
import com.learn.user.dto.PageResponse;
import com.learn.user.entity.Address;
import com.learn.user.entity.User;
import com.learn.user.exception.ResourceNotFoundException;
import com.learn.user.mapper.AddressMapper;
import com.learn.user.repository.AddressRepository;
import com.learn.user.repository.UserRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Every method takes the caller's userId and only ever touches that user's addresses
@Service
@Transactional(readOnly = true)
public class AddressService {

    private static final String ADDRESS = "Address";
    private static final String USER = "User";

    private final AddressRepository addressRepository;
    private final UserRepository userRepository;
    private final AddressMapper addressMapper;

    public AddressService(
            AddressRepository addressRepository, UserRepository userRepository, AddressMapper addressMapper) {
        this.addressRepository = addressRepository;
        this.userRepository = userRepository;
        this.addressMapper = addressMapper;
    }

    @Transactional
    public AddressResponse create(Long userId, AddressRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException(USER, userId));
        Address address = new Address(
                user, request.street(), request.city(), request.postalCode(), request.country());
        return addressMapper.toResponse(addressRepository.save(address));
    }

    public PageResponse<AddressResponse> getAll(Long userId, Pageable pageable) {
        return PageResponse.from(addressRepository.findByUserId(userId, pageable).map(addressMapper::toResponse));
    }

    public AddressResponse getById(Long userId, Long addressId) {
        return addressMapper.toResponse(findOwnedOrThrow(userId, addressId));
    }

    @Transactional
    public AddressResponse update(Long userId, Long addressId, AddressRequest request) {
        Address address = findOwnedOrThrow(userId, addressId);
        // Dirty checking: no save() call needed
        address.update(request.street(), request.city(), request.postalCode(), request.country());
        // Flush early so updatedAt is set before the response is built
        addressRepository.flush();
        return addressMapper.toResponse(address);
    }

    @Transactional
    public void delete(Long userId, Long addressId) {
        addressRepository.delete(findOwnedOrThrow(userId, addressId));
    }

    // 404, not 403, for someone else's address: a 403 would confirm that the id exists
    private Address findOwnedOrThrow(Long userId, Long addressId) {
        return addressRepository.findByIdAndUserId(addressId, userId)
                .orElseThrow(() -> new ResourceNotFoundException(ADDRESS, addressId));
    }
}
