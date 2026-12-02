package com.learn.user;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.learn.user.entity.Role;
import com.learn.user.entity.User;
import com.learn.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

// Full stack: controller, service, Hibernate, Flyway and a real Postgres
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class UserServiceApplicationTests {

    private static final String ADDRESS_BODY =
            "{\"street\":\"12 MG Road\",\"city\":\"%s\",\"postalCode\":\"600001\",\"country\":\"IN\"}";

    @Autowired
    private MockMvc mockMvc;

    // Users are saved directly until POST /auth/register exists
    @Autowired
    private UserRepository userRepository;

    @Test
    void addressLifecycleWithOwnershipChecks() throws Exception {
        String owner = userIdOf("owner@example.com");
        String stranger = userIdOf("stranger@example.com");

        String addressUrl = mockMvc.perform(post("/users/me/addresses")
                        .header("X-User-Id", owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(ADDRESS_BODY.formatted("Chennai")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Location");

        mockMvc.perform(put(addressUrl)
                        .header("X-User-Id", owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(ADDRESS_BODY.formatted("Madurai")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.city").value("Madurai"));

        // Someone else gets 404 for read, update and delete, as if the address did not exist
        mockMvc.perform(get(addressUrl).header("X-User-Id", stranger)).andExpect(status().isNotFound());
        mockMvc.perform(delete(addressUrl).header("X-User-Id", stranger)).andExpect(status().isNotFound());
        mockMvc.perform(get("/users/me/addresses").header("X-User-Id", stranger))
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(delete(addressUrl).header("X-User-Id", owner)).andExpect(status().isNoContent());
        mockMvc.perform(get(addressUrl).header("X-User-Id", owner)).andExpect(status().isNotFound());
    }

    private String userIdOf(String email) {
        return String.valueOf(userRepository.save(new User(email, "not-a-real-hash", Role.USER)).getId());
    }
}
