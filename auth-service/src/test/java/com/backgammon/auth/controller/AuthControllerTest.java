package com.backgammon.auth.controller;

import com.backgammon.auth.repository.UserAccountRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:authtest;DB_CLOSE_DELAY=-1",
        "backgammon.auth.jwt-secret=test-jwt-secret-key-for-auth-service-tests-32b!"
})
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserAccountRepository userAccountRepository;

    @BeforeEach
    void setUp() {
        userAccountRepository.deleteAll();
    }

    @Test
    void registerLoginMeAndValidateLifecycle() throws Exception {
        String registerBody = objectMapper.writeValueAsString(
                Map.of("username", "Alice", "password", "secret123")
        );

        MvcResult registered = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresInSeconds").isNumber())
                .andExpect(jsonPath("$.user.username").value("Alice"))
                .andExpect(jsonPath("$.user.id").isNotEmpty())
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist())
                .andReturn();

        JsonNode registerJson = objectMapper.readTree(registered.getResponse().getContentAsString());
        String token = registerJson.get("token").asText();
        assertThat(token).isNotBlank();
        assertThat(registered.getResponse().getContentAsString()).doesNotContain("passwordHash");

        // Login with valid credentials (case-insensitive username match)
        String loginBody = objectMapper.writeValueAsString(
                Map.of("username", "alice", "password", "secret123")
        );
        MvcResult loggedIn = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.username").value("Alice"))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn();

        String loginToken = objectMapper.readTree(loggedIn.getResponse().getContentAsString())
                .get("token").asText();

        // /me succeeds with valid token
        mockMvc.perform(get("/api/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + loginToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("Alice"));

        // /validate returns 200 valid=true
        mockMvc.perform(get("/api/auth/validate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + loginToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.user.username").value("Alice"));

        // /logout returns 204
        mockMvc.perform(post("/api/auth/logout"))
                .andExpect(status().isNoContent());
    }

    @Test
    void duplicateUsernameCaseInsensitiveReturnsConflict() throws Exception {
        String body1 = objectMapper.writeValueAsString(
                Map.of("username", "BobPlayer", "password", "password123")
        );
        String body2 = objectMapper.writeValueAsString(
                Map.of("username", "bobplayer", "password", "otherpass123")
        );

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body1))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body2))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void invalidRegistrationInputsReturnBadRequest() throws Exception {
        String badUsername = objectMapper.writeValueAsString(
                Map.of("username", "a!", "password", "password123")
        );
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(badUsername))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());

        String shortPassword = objectMapper.writeValueAsString(
                Map.of("username", "validuser", "password", "123")
        );
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(shortPassword))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void invalidCredentialsAndInvalidTokensReturnUnauthorized() throws Exception {
        String registerBody = objectMapper.writeValueAsString(
                Map.of("username", "Charlie", "password", "correctpass")
        );
        MvcResult registered = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody))
                .andExpect(status().isCreated())
                .andReturn();
        String validToken = objectMapper.readTree(registered.getResponse().getContentAsString())
                .get("token").asText();

        // Wrong password
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", "Charlie", "password", "wrongpass"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").exists());

        // Unknown user
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", "nobody", "password", "whatever123"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").exists());

        // Missing token on /me and /validate
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").exists());
        mockMvc.perform(get("/api/auth/validate"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.valid").value(false));

        // Tampered token on /me and /validate
        String tampered = validToken.substring(0, validToken.length() - 2) + "xx";
        mockMvc.perform(get("/api/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tampered))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").exists());
        mockMvc.perform(get("/api/auth/validate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tampered))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.valid").value(false));

        // H2 console is disabled outside the local profile
        mockMvc.perform(get("/h2-console"))
                .andExpect(status().isForbidden());
    }
}
