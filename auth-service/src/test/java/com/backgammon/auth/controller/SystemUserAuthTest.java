package com.backgammon.auth.controller;

import com.backgammon.auth.model.UserAccount;
import com.backgammon.auth.repository.UserAccountRepository;
import com.backgammon.auth.security.JwtTokenService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
        "spring.datasource.url=jdbc:h2:mem:systemuserauthtest;DB_CLOSE_DELAY=-1",
        "backgammon.auth.jwt-secret=test-jwt-secret-key-for-system-user-tests-32b!",
        "backgammon.auth.system-user.enabled=true",
        "backgammon.auth.system-user.username=system-importer",
        "backgammon.auth.system-user.password=test-system-password-123"
})
class SystemUserAuthTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserAccountRepository userAccountRepository;

    @Autowired
    private JwtTokenService jwtTokenService;

    @Test
    void systemUserIsInitializedWithSystemRoleAndCanLookupUsers() throws Exception {
        UserAccount systemAccount = userAccountRepository.findByUsernameNormalized("system-importer")
                .orElseThrow();
        assertThat(systemAccount.getRole()).isEqualTo(UserAccount.ROLE_SYSTEM);

        // Login as system user
        MvcResult sysLogin = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "system-importer",
                                "password", "test-system-password-123"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.username").value("system-importer"))
                .andExpect(jsonPath("$.user.role").value("SYSTEM"))
                .andReturn();

        JsonNode sysJson = objectMapper.readTree(sysLogin.getResponse().getContentAsString());
        String sysToken = sysJson.get("token").asText();
        JwtTokenService.JwtClaims claims = jwtTokenService.verifyToken(sysToken).orElseThrow();
        assertThat(claims.role()).isEqualTo(UserAccount.ROLE_SYSTEM);

        // Register a regular user
        MvcResult userReg = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "LookupTarget",
                                "password", "userpass123"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.role").value("USER"))
                .andReturn();
        String userToken = objectMapper.readTree(userReg.getResponse().getContentAsString())
                .get("token").asText();

        // System token can look up users (case-insensitive)
        mockMvc.perform(get("/api/auth/system/users/lookuptarget")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sysToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("LookupTarget"))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.id").isNotEmpty());

        // Unknown user returns 404
        mockMvc.perform(get("/api/auth/system/users/does-not-exist")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sysToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").exists());

        // Regular user token is rejected with 403
        mockMvc.perform(get("/api/auth/system/users/lookuptarget")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").exists());

        // Missing token is rejected with 401
        mockMvc.perform(get("/api/auth/system/users/lookuptarget"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").exists());
    }
}
