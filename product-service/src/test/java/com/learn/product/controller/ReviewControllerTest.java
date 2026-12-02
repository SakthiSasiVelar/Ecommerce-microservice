package com.learn.product.controller;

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

import com.learn.product.dto.PageResponse;
import com.learn.product.dto.ReviewRequest;
import com.learn.product.dto.ReviewResponse;
import com.learn.product.service.ReviewService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ReviewController.class)
class ReviewControllerTest {

    private static final String VALID_BODY = "{\"rating\":4,\"comment\":\"Good\"}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ReviewService reviewService;

    @Test
    void createReturns201AndTakesTheReviewerFromTheHeader() throws Exception {
        when(reviewService.create(eq(5L), eq(42L), any())).thenReturn(sampleResponse());

        mockMvc.perform(post("/products/5/reviews")
                        .header("X-User-Id", "42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/reviews/3"))
                .andExpect(jsonPath("$.userId").value(42));

        verify(reviewService).create(5L, 42L, new ReviewRequest(4, "Good"));
    }

    @Test
    void createReturns400WithoutUserHeader() throws Exception {
        mockMvc.perform(post("/products/5/reviews").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
        verifyNoInteractions(reviewService);
    }

    @Test
    void createReturns400WhenRatingIsAboveFive() throws Exception {
        mockMvc.perform(post("/products/5/reviews")
                        .header("X-User-Id", "42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":6}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("rating must be less than or equal to 5"));
    }

    @Test
    void listReturnsAPageOfReviews() throws Exception {
        when(reviewService.getByProduct(eq(5L), any()))
                .thenReturn(new PageResponse<>(List.of(sampleResponse()), 0, 20, 1, 1));

        mockMvc.perform(get("/products/5/reviews"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].rating").value(4))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void updateReturns200() throws Exception {
        when(reviewService.update(eq(3L), any())).thenReturn(sampleResponse());

        mockMvc.perform(put("/reviews/3").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(3));
    }

    @Test
    void deleteReturns204() throws Exception {
        mockMvc.perform(delete("/reviews/3"))
                .andExpect(status().isNoContent());
    }

    private static ReviewResponse sampleResponse() {
        return new ReviewResponse(3L, 5L, 42L, 4, "Good", null, null, "42");
    }
}
