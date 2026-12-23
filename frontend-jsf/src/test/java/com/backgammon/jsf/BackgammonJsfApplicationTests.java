package com.backgammon.jsf;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BackgammonJsfApplicationTests {

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void loginPageRendersSuccessfully() {
        ResponseEntity<String> response = restTemplate.getForEntity("/login.xhtml", String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody())
                .contains("Backgammon")
                .contains("Sign In")
                .contains("Create Account");
    }
}
