package com.backgammon.config;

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
        "spring.datasource.url=jdbc:h2:mem:h2consolebackendtest;DB_CLOSE_DELAY=-1",
        "backgammon.games-log-dir=target/test-games-h2"
})
class H2ConsoleLocalProfileTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void h2ConsoleIsAccessibleInLocalProfileWithSameOriginFramesWhileApiRemainsProtected() {
        ResponseEntity<String> consoleResponse = restTemplate.getForEntity("/h2-console/", String.class);
        assertThat(consoleResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(consoleResponse.getHeaders().getFirst("X-Frame-Options")).isEqualTo("SAMEORIGIN");
        assertThat(consoleResponse.getBody()).containsIgnoringCase("H2 Console");

        ResponseEntity<String> apiResponse = restTemplate.getForEntity("/api/games/gemini/status", String.class);
        assertThat(apiResponse.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}
