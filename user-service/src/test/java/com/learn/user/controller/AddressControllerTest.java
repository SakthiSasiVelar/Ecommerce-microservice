package com.learn.user.controller;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.learn.user.dto.AddressRequest;
import com.learn.user.dto.AddressResponse;
import com.learn.user.dto.PageResponse;
import com.learn.user.exception.ResourceNotFoundException;
import com.learn.user.service.AddressService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AddressController.class)
class AddressControllerTest {

    private static final String VALID_BODY =
            "{\"street\":\"12 MG Road\",\"city\":\"Chennai\",\"postalCode\":\"600001\",\"country\":\"IN\"}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AddressService addressService;

    @Test
    void createReturns201WithLocationAndUsesTheCallerFromTheHeader() throws Exception {
        when(addressService.create(eq(42L), any())).thenReturn(sampleResponse());

        mockMvc.perform(post("/users/me/addresses")
                        .header("X-User-Id", "42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/users/me/addresses/3"))
                .andExpect(jsonPath("$.city").value("Chennai"));

        verify(addressService).create(42L, new AddressRequest("12 MG Road", "Chennai", "600001", "IN"));
    }

    @Test
    void createReturns400WithoutUserHeader() throws Exception {
        mockMvc.perform(post("/users/me/addresses").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
        verifyNoInteractions(addressService);
    }

    @Test
    void createReturns400ForInvalidCountryCode() throws Exception {
        String body = VALID_BODY.replace("\"IN\"", "\"India\"");

        mockMvc.perform(post("/users/me/addresses")
                        .header("X-User-Id", "42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("country")));
    }

    @Test
    void listReturnsOnlyTheCallersPage() throws Exception {
        when(addressService.getAll(eq(42L), any()))
                .thenReturn(new PageResponse<>(List.of(sampleResponse()), 0, 20, 1, 1));

        mockMvc.perform(get("/users/me/addresses").header("X-User-Id", "42"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(3));
    }

    // Another user's address looks exactly like a missing one
    @Test
    void getReturns404ForAddressOfAnotherUser() throws Exception {
        when(addressService.getById(7L, 3L)).thenThrow(new ResourceNotFoundException("Address", 3L));

        mockMvc.perform(get("/users/me/addresses/3").header("X-User-Id", "7"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Address not found with id 3"));
    }

    @Test
    void updateReturns200() throws Exception {
        when(addressService.update(eq(42L), eq(3L), any())).thenReturn(sampleResponse());

        mockMvc.perform(put("/users/me/addresses/3")
                        .header("X-User-Id", "42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isOk());
    }

    @Test
    void deleteReturns204() throws Exception {
        mockMvc.perform(delete("/users/me/addresses/3").header("X-User-Id", "42"))
                .andExpect(status().isNoContent());

        verify(addressService).delete(42L, 3L);
    }

    private static AddressResponse sampleResponse() {
        return new AddressResponse(3L, "12 MG Road", "Chennai", "600001", "IN", null, null);
    }
}
