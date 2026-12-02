package com.learn.product.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.learn.product.dto.PageResponse;
import com.learn.product.dto.ProductPatchRequest;
import com.learn.product.dto.ProductResponse;
import com.learn.product.dto.ProductSearchCriteria;
import com.learn.product.entity.Product;
import com.learn.product.exception.ResourceNotFoundException;
import com.learn.product.service.ProductService;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.data.core.TypeInformation;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ProductController.class)
class ProductControllerTest {

    private static final String VALID_BODY =
            "{\"name\":\"Phone\",\"description\":\"A phone\",\"price\":199.99,\"stock\":10,\"categoryId\":1}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductService productService;

    @Test
    void createReturns201WithLocationHeader() throws Exception {
        when(productService.create(any())).thenReturn(sampleResponse());

        mockMvc.perform(post("/products").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/products/7"))
                .andExpect(jsonPath("$.categoryName").value("Phones"));
    }

    // @ValidPrice: Digits matches the NUMERIC(12, 2) column
    @Test
    void createReturns400WhenPriceHasMoreThanTwoDecimals() throws Exception {
        String body = VALID_BODY.replace("199.99", "1.999");

        mockMvc.perform(post("/products").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("price")));
        verifyNoInteractions(productService);
    }

    @Test
    void createReturns400WhenStockIsNegative() throws Exception {
        String body = VALID_BODY.replace("\"stock\":10", "\"stock\":-1");

        mockMvc.perform(post("/products").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("stock")));
    }

    @Test
    void searchPassesQueryParametersAsCriteria() throws Exception {
        when(productService.search(any(), any())).thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/products")
                        .param("name", "pho")
                        .param("categoryId", "1")
                        .param("minPrice", "10")
                        .param("maxPrice", "500"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        ArgumentCaptor<ProductSearchCriteria> criteria = ArgumentCaptor.forClass(ProductSearchCriteria.class);
        verify(productService).search(criteria.capture(), any(Pageable.class));
        assertThat(criteria.getValue())
                .isEqualTo(new ProductSearchCriteria("pho", 1L, new BigDecimal("10"), new BigDecimal("500")));
    }

    // Custom class level validator @ValidPriceRange
    @Test
    void searchReturns400WhenMinPriceIsAboveMaxPrice() throws Exception {
        mockMvc.perform(get("/products").param("minPrice", "500").param("maxPrice", "10"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("minPrice must not be greater than maxPrice"));
        verifyNoInteractions(productService);
    }

    @Test
    void searchReturns400WhenPriceIsNotANumber() throws Exception {
        mockMvc.perform(get("/products").param("minPrice", "cheap"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("minPrice has an invalid value"));
    }

    @Test
    void searchReturns400ForUnknownSortProperty() throws Exception {
        when(productService.search(any(), any()))
                .thenThrow(new PropertyReferenceException("colour", TypeInformation.of(Product.class), List.of()));

        mockMvc.perform(get("/products").param("sort", "colour"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Unknown sort property colour"));
    }

    @Test
    void getReturns404WhenMissing() throws Exception {
        when(productService.getById(99L)).thenThrow(new ResourceNotFoundException("Product", 99L));

        mockMvc.perform(get("/products/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Product not found with id 99"));
    }

    @Test
    void patchSendsOnlyTheFieldsInTheBody() throws Exception {
        when(productService.patch(eq(7L), any())).thenReturn(sampleResponse());

        mockMvc.perform(patch("/products/7").contentType(MediaType.APPLICATION_JSON).content("{\"stock\":3}"))
                .andExpect(status().isOk());

        verify(productService).patch(7L, new ProductPatchRequest(null, 3));
    }

    @Test
    void concurrentUpdateReturns409() throws Exception {
        when(productService.update(eq(7L), any()))
                .thenThrow(new ObjectOptimisticLockingFailureException(Product.class, 7L));

        mockMvc.perform(put("/products/7").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("changed by another request")));
    }

    @Test
    void deleteReturns204() throws Exception {
        mockMvc.perform(delete("/products/7"))
                .andExpect(status().isNoContent());
    }

    private static ProductResponse sampleResponse() {
        return new ProductResponse(7L, "Phone", "A phone", new BigDecimal("199.99"), 10, 1L, "Phones", 0L,
                null, null, "system");
    }
}
