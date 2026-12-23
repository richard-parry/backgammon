package com.backgammon.persistence;

import com.backgammon.persistence.entity.MatchEntity;
import com.backgammon.persistence.repository.GameRepository;
import com.backgammon.persistence.repository.MatchRepository;
import com.backgammon.persistence.repository.UserMatchResultRepository;
import com.backgammon.security.TestJwtHelper;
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

import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "backgammon.games-log-dir=target/test-games-study-db",
        "spring.datasource.url=jdbc:h2:mem:studyreportdbtest;DB_CLOSE_DELAY=-1"
})
class StudyReportDatabaseIntegrationTest {

    private static final String SYSTEM_TOKEN = TestJwtHelper.validSystemToken("sys-importer", "system-importer");
    private static final String ALICE_ID = "user-alice";
    private static final String ALICE_TOKEN = TestJwtHelper.validToken(ALICE_ID, "alice");
    private static final String BOB_ID = "user-bob";
    private static final String BOB_TOKEN = TestJwtHelper.validToken(BOB_ID, "bob");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MatchRepository matchRepository;

    @Autowired
    private GameRepository gameRepository;

    @Autowired
    private UserMatchResultRepository resultRepository;

    @BeforeEach
    void cleanDb() {
        resultRepository.deleteAll();
        gameRepository.deleteAll();
        matchRepository.deleteAll();
    }

    private static Path resolveExternalMat(String filename) throws Exception {
        URL url = StudyReportDatabaseIntegrationTest.class.getResource("/mat-fixtures/external-games");
        if (url == null) {
            throw new IllegalStateException("Missing fixture directory");
        }
        return Path.of(url.toURI()).resolve(filename);
    }

    private JsonNode importMatch(String filename, String userId, String username, String playerName) throws Exception {
        String content = Files.readString(resolveExternalMat(filename), StandardCharsets.UTF_8);
        MvcResult res = mockMvc.perform(post("/api/imports/mat")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + SYSTEM_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "filename", filename,
                                "content", content,
                                "playerName", playerName,
                                "targetUserId", userId,
                                "targetUsername", username
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    private String createEmptyGame(String token) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/games")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"gameMode\":\"ONE_PLAYER\",\"cpuLevel\":\"EXPERT\",\"matchLength\":3}"))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
    }

    @Test
    void studyReportIncludesImportedDatabaseMatchesWithPerMatchPerspectiveAndUserIsolation() throws Exception {
        JsonNode m1 = importMatch("daison_amirrezatalebi_22122026_54047135.mat", ALICE_ID, "alice", "daison");
        JsonNode m2 = importMatch("daison_gior60_22122026_54076825.mat", ALICE_ID, "alice", "daison");
        JsonNode m3 = importMatch("daison_Marc Olsen_22122026_54050202.mat", ALICE_ID, "alice", "daison");
        importMatch("daison_sinataghilou_22122026_54159070.mat", BOB_ID, "bob", "daison");

        // Verify user_perspective persisted on import
        MatchEntity e1 = matchRepository.findById(m1.get("matchId").asText()).orElseThrow();
        MatchEntity e3 = matchRepository.findById(m3.get("matchId").asText()).orElseThrow();
        assertThat(e1.getUserPerspective().name()).isEqualTo("BLACK");
        assertThat(e3.getUserPerspective().name()).isEqualTo("WHITE");

        int expectedWins = 0;
        int expectedLosses = 0;
        for (JsonNode m : new JsonNode[]{m1, m2, m3}) {
            if (m.get("userWon").asBoolean()) {
                expectedWins++;
            } else {
                expectedLosses++;
            }
        }

        // Brand-new 0-turn live game for alice
        String aliceGameId = createEmptyGame(ALICE_TOKEN);

        // LAST_10 includes all 3 imported matches for alice (and excludes empty live game + bob's match)
        MvcResult last10Res = mockMvc.perform(post("/api/games/{id}/study-report", aliceGameId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ALICE_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"player\":\"WHITE\",\"model\":\"gemini-4-hydrogen\",\"scope\":\"LAST_10\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scope").value("LAST_10"))
                .andExpect(jsonPath("$.matchesAnalyzed").value(3))
                .andExpect(jsonPath("$.matchesWon").value(expectedWins))
                .andExpect(jsonPath("$.matchesLost").value(expectedLosses))
                .andReturn();

        JsonNode last10 = objectMapper.readTree(last10Res.getResponse().getContentAsString());
        assertThat(last10.get("stats").get("totalTurnsAnalyzed").asInt()).isGreaterThan(0);
        assertThat(last10.get("matchTimeline")).hasSize(3);
        for (JsonNode pt : last10.get("matchTimeline")) {
            assertThat(pt.get("opponentName").asText()).isNotEqualToIgnoringCase("daison");
        }
        // Doubles dice normalized to length 2 on key moments
        for (JsonNode km : last10.get("keyMoments")) {
            assertThat(km.get("dice").size()).isEqualTo(2);
        }

        // ALL returns the same 3 matches and hits cache cleanly
        MvcResult allRes = mockMvc.perform(post("/api/games/{id}/study-report", aliceGameId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ALICE_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"player\":\"WHITE\",\"model\":\"gemini-4-hydrogen\",\"scope\":\"ALL\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scope").value("ALL"))
                .andExpect(jsonPath("$.matchesAnalyzed").value(3))
                .andReturn();
        JsonNode allJson = objectMapper.readTree(allRes.getResponse().getContentAsString());
        assertThat(allJson.get("stats").get("totalTurnsAnalyzed").asInt())
                .isEqualTo(last10.get("stats").get("totalTurnsAnalyzed").asInt());

        // LAST_1 on empty live game falls back to latest imported match
        mockMvc.perform(post("/api/games/{id}/study-report", aliceGameId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ALICE_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"player\":\"WHITE\",\"model\":\"gemini-4-hydrogen\",\"scope\":\"LAST_1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matchesAnalyzed").value(1))
                .andExpect(jsonPath("$.matTranscript").isNotEmpty());

        // User isolation: bob sees only bob's 1 imported match
        String bobGameId = createEmptyGame(BOB_TOKEN);
        mockMvc.perform(post("/api/games/{id}/study-report", bobGameId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + BOB_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"player\":\"WHITE\",\"model\":\"gemini-4-hydrogen\",\"scope\":\"ALL\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matchesAnalyzed").value(1))
                .andExpect(jsonPath("$.matchTimeline[0].opponentName").value("sinataghilou"));
    }

    @Test
    void legacyImportedMatchesWithoutUserPerspectiveColumnStillResolvePerspectiveFromWinner() throws Exception {
        JsonNode m1 = importMatch("daison_amirrezatalebi_22122026_54047135.mat", ALICE_ID, "alice", "daison");
        MatchEntity entity = matchRepository.findById(m1.get("matchId").asText()).orElseThrow();
        entity.setUserPerspective(null);
        matchRepository.saveAndFlush(entity);

        String aliceGameId = createEmptyGame(ALICE_TOKEN);
        mockMvc.perform(post("/api/games/{id}/study-report", aliceGameId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ALICE_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"player\":\"WHITE\",\"model\":\"gemini-4-hydrogen\",\"scope\":\"ALL\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matchesAnalyzed").value(1))
                .andExpect(jsonPath("$.matchesWon").value(1))
                .andExpect(jsonPath("$.matchTimeline[0].opponentName").value("amirrezatalebi"));
    }
}
