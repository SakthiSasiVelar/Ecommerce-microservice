package com.learn.product;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

// Full stack: controller, service, Hibernate, Flyway and a real Postgres.
// Data is committed and shared between tests, so every test uses its own category name
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ProductServiceApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void createdCategoryCanBeReadBack() throws Exception {
        String location = mockMvc.perform(post("/categories")
                        .header("X-User-Id", "user-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Books\",\"description\":\"Printed books\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.createdBy").value("user-1"))
                .andReturn().getResponse().getHeader("Location");

        mockMvc.perform(get(location))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Books"));
    }

    @Test
    void productLifecycleEndsWithSoftDelete() throws Exception {
        long categoryId = createCategory("Phones");
        String productUrl = createProduct(categoryId, "Budget phone", "99.00");

        mockMvc.perform(get(productUrl))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categoryName").value("Phones"))
                .andExpect(jsonPath("$.version").value(0));

        // PATCH changes stock only, and the version goes up
        mockMvc.perform(patch(productUrl).contentType(MediaType.APPLICATION_JSON).content("{\"stock\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stock").value(3))
                .andExpect(jsonPath("$.name").value("Budget phone"))
                .andExpect(jsonPath("$.version").value(1));

        mockMvc.perform(get("/products").param("name", "budget").param("categoryId", String.valueOf(categoryId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].categoryName").value("Phones"));

        mockMvc.perform(delete(productUrl)).andExpect(status().isNoContent());
        mockMvc.perform(get(productUrl)).andExpect(status().isNotFound());

        // The soft-deleted row still points to the category, so the category cannot be removed
        mockMvc.perform(delete("/categories/" + categoryId)).andExpect(status().isConflict());
    }

    @Test
    void reviewLifecycleEndsWithHardDelete() throws Exception {
        long categoryId = createCategory("Novels");
        String reviewsUrl = createProduct(categoryId, "Mystery novel", "12.50") + "/reviews";

        String reviewUrl = mockMvc.perform(post(reviewsUrl)
                        .header("X-User-Id", "42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":4,\"comment\":\"Good\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(42))
                .andReturn().getResponse().getHeader("Location");

        mockMvc.perform(put(reviewUrl).contentType(MediaType.APPLICATION_JSON).content("{\"rating\":5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rating").value(5));

        mockMvc.perform(get(reviewsUrl)).andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(delete(reviewUrl)).andExpect(status().isNoContent());
        mockMvc.perform(get(reviewsUrl)).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void unknownSortPropertyReturns400() throws Exception {
        mockMvc.perform(get("/products").param("sort", "colour"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Unknown sort property colour"));
    }

    private long createCategory(String name) throws Exception {
        String location = mockMvc.perform(post("/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Location");
        return Long.parseLong(location.substring(location.lastIndexOf('/') + 1));
    }

    private String createProduct(long categoryId, String name, String price) throws Exception {
        String body = "{\"name\":\"%s\",\"price\":%s,\"stock\":10,\"categoryId\":%d}"
                .formatted(name, price, categoryId);
        return mockMvc.perform(post("/products").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Location");
    }
}
