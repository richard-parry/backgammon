package com.backgammon.auth.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("local")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:h2consoleauthtest;DB_CLOSE_DELAY=-1"
})
class H2ConsoleLocalProfileTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void h2ConsoleIsAccessibleInLocalProfileWithSameOriginFramesWhileAuthRulesRemain() {
        ResponseEntity<String> consoleResponse = restTemplate.getForEntity("/h2-console/", String.class);
        assertThat(consoleResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(consoleResponse.getHeaders().getFirst("X-Frame-Options")).isEqualTo("SAMEORIGIN");
        assertThat(consoleResponse.getBody()).containsIgnoringCase("H2 Console");

        ResponseEntity<String> validateResponse = restTemplate.getForEntity("/api/auth/validate", String.class);
        assertThat(validateResponse.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}
