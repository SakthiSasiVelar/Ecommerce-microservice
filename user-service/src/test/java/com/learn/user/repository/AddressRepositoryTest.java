package com.learn.user.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.learn.user.TestcontainersConfiguration;
import com.learn.user.config.JpaAuditingConfig;
import com.learn.user.entity.Address;
import com.learn.user.entity.Role;
import com.learn.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;

// Use the real Postgres container instead of the default in-memory database
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, JpaAuditingConfig.class})
class AddressRepositoryTest {

    @Autowired
    private AddressRepository addressRepository;

    @Autowired
    private UserRepository userRepository;

    private User ana;
    private User ben;

    @BeforeEach
    void createUsers() {
        ana = userRepository.save(new User("ana@example.com", "not-a-real-hash", Role.USER));
        ben = userRepository.save(new User("ben@example.com", "not-a-real-hash", Role.USER));
    }

    @Test
    void ownerCanFindTheirAddressButOthersCannot() {
        Address address = addressRepository.save(new Address(ana, "1 Main St", "Chennai", "600001", "IN"));

        assertThat(addressRepository.findByIdAndUserId(address.getId(), ana.getId())).isPresent();
        assertThat(addressRepository.findByIdAndUserId(address.getId(), ben.getId())).isEmpty();
    }

    @Test
    void listContainsOnlyTheOwnersAddresses() {
        addressRepository.save(new Address(ana, "1 Main St", "Chennai", "600001", "IN"));
        addressRepository.save(new Address(ben, "2 Side St", "Mumbai", "400001", "IN"));

        assertThat(addressRepository.findByUserId(ana.getId(), PageRequest.of(0, 10)).getContent())
                .extracting(Address::getCity)
                .containsExactly("Chennai");
    }
}
