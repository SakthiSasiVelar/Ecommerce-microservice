package com.learn.user.controller;

import com.learn.user.config.RequestHeaders;
import com.learn.user.dto.AddressRequest;
import com.learn.user.dto.AddressResponse;
import com.learn.user.dto.PageResponse;
import com.learn.user.service.AddressService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// "me" in the path: the user comes from the X-User-Id header set by the gateway, never from the URL or body
@RestController
@RequestMapping("/users/me/addresses")
public class AddressController {

    private static final String BASE_PATH = "/users/me/addresses/";

    private final AddressService addressService;

    public AddressController(AddressService addressService) {
        this.addressService = addressService;
    }

    @PostMapping
    public ResponseEntity<AddressResponse> create(
            @RequestHeader(RequestHeaders.USER_ID) Long userId, @Valid @RequestBody AddressRequest request) {
        AddressResponse created = addressService.create(userId, request);
        return ResponseEntity.created(URI.create(BASE_PATH + created.id())).body(created);
    }

    @GetMapping
    public PageResponse<AddressResponse> getAll(
            @RequestHeader(RequestHeaders.USER_ID) Long userId, @PageableDefault(size = 20, sort = "id") Pageable pageable) {
        return addressService.getAll(userId, pageable);
    }

    @GetMapping("/{addressId}")
    public AddressResponse getById(@RequestHeader(RequestHeaders.USER_ID) Long userId, @PathVariable Long addressId) {
        return addressService.getById(userId, addressId);
    }

    @PutMapping("/{addressId}")
    public AddressResponse update(
            @RequestHeader(RequestHeaders.USER_ID) Long userId,
            @PathVariable Long addressId,
            @Valid @RequestBody AddressRequest request) {
        return addressService.update(userId, addressId, request);
    }

    @DeleteMapping("/{addressId}")
    public ResponseEntity<Void> delete(@RequestHeader(RequestHeaders.USER_ID) Long userId, @PathVariable Long addressId) {
        addressService.delete(userId, addressId);
        return ResponseEntity.noContent().build();
    }
}
