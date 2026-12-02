package com.learn.user.repository;

import com.learn.user.entity.Address;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AddressRepository extends JpaRepository<Address, Long> {

    Page<Address> findByUserId(Long userId, Pageable pageable);

    // Ownership is part of the query: another user's address is simply not found
    Optional<Address> findByIdAndUserId(Long id, Long userId);
}
