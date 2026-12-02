package com.learn.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.learn.user.dto.AddressRequest;
import com.learn.user.entity.Address;
import com.learn.user.entity.Role;
import com.learn.user.entity.User;
import com.learn.user.exception.ResourceNotFoundException;
import com.learn.user.mapper.AddressMapper;
import com.learn.user.repository.AddressRepository;
import com.learn.user.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AddressServiceTest {

    private static final AddressRequest REQUEST = new AddressRequest("12 MG Road", "Chennai", "600001", "IN");

    @Mock
    private AddressRepository addressRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private AddressMapper addressMapper;

    @InjectMocks
    private AddressService addressService;

    @Test
    void createRejectsUnknownUser() {
        when(userRepository.findById(42L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> addressService.create(42L, REQUEST))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("User not found with id 42");
        verify(addressRepository, never()).save(any());
    }

    @Test
    void getByIdHidesAddressesOfOtherUsers() {
        when(addressRepository.findByIdAndUserId(3L, 7L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> addressService.getById(7L, 3L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Address not found with id 3");
    }

    @Test
    void updateChangesTheManagedEntityWithoutCallingSave() {
        Address address = new Address(sampleUser(), "Old street", "Madurai", "625001", "IN");
        when(addressRepository.findByIdAndUserId(3L, 42L)).thenReturn(Optional.of(address));

        addressService.update(42L, 3L, REQUEST);

        assertThat(address.getStreet()).isEqualTo("12 MG Road");
        assertThat(address.getCity()).isEqualTo("Chennai");
        verify(addressRepository, never()).save(any());
    }

    @Test
    void deleteDoesNothingToAnotherUsersAddress() {
        when(addressRepository.findByIdAndUserId(3L, 7L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> addressService.delete(7L, 3L))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(addressRepository, never()).delete(any());
    }

    private static User sampleUser() {
        return new User("ana@example.com", "not-a-real-hash", Role.USER);
    }
}
