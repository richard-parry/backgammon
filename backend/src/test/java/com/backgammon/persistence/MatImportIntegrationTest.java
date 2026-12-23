package com.backgammon.persistence;

import com.backgammon.mat.MatContentHasher;
import com.backgammon.persistence.entity.MatchEntity;
import com.backgammon.persistence.entity.UserMatchResultEntity;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "backgammon.games-log-dir=target/test-games-mat-import",
        "spring.datasource.url=jdbc:h2:mem:matimportintegrationtest;DB_CLOSE_DELAY=-1"
})
class MatImportIntegrationTest {

    private static final String SYSTEM_ID = "sys-importer-1";
    private static final String SYSTEM_TOKEN = TestJwtHelper.validSystemToken(SYSTEM_ID, "system-importer");
    private static final String USER_ID = "player-alice";
    private static final String USER_TOKEN = TestJwtHelper.validToken(USER_ID, "alice");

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
        String resourceDir = "/mat-fixtures/external-games";
        URL url = MatImportIntegrationTest.class.getResource(resourceDir);
        if (url == null) {
            throw new IllegalStateException("Could not locate test fixture directory on classpath: " + resourceDir);
        }
        Path file = Path.of(url.toURI()).resolve(filename);
        if (!Files.isRegularFile(file)) {
            throw new IllegalStateException("Could not locate external mat fixture: " + filename);
        }
        return file;
    }

    @Test
    void enforcesSystemRoleOnImportEndpoints() throws Exception {
        mockMvc.perform(get("/api/imports/mat/exists").param("contentHash", "abc"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/imports/mat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/imports/mat/exists")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER_TOKEN)
                        .param("contentHash", "abc"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/imports/mat")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"filename\":\"test.mat\",\"content\":\"x\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void importsMatchesUpdatesAllThreeTablesAndPreventsDuplicates() throws Exception {
        String file1 = "daison_amirrezatalebi_22122026_54047135.mat";
        String content1 = Files.readString(resolveExternalMat(file1), StandardCharsets.UTF_8);
        String hash1 = MatContentHasher.sha256(content1);

        // Before import: exists returns false
        mockMvc.perform(get("/api/imports/mat/exists")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + SYSTEM_TOKEN)
                        .param("contentHash", hash1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alreadyImported").value(false));

        // Import as target user alice with perspective player "daison" (Player 2, who WON 7-2)
        MvcResult importRes = mockMvc.perform(post("/api/imports/mat")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + SYSTEM_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "filename", file1,
                                "content", content1,
                                "playerName", "daison",
                                "targetUserId", USER_ID,
                                "targetUsername", "alice"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("IMPORTED"))
                .andExpect(jsonPath("$.matchLength").value(7))
                .andExpect(jsonPath("$.gamesImported").value(6))
                .andExpect(jsonPath("$.winner").value("BLACK"))
                .andExpect(jsonPath("$.userWon").value(true))
                .andExpect(jsonPath("$.ownerUserId").value(USER_ID))
                .andReturn();

        String matchId = objectMapper.readTree(importRes.getResponse().getContentAsString())
                .get("matchId").asText();

        // Verify matches, games, and user_match_results tables
        MatchEntity savedMatch = matchRepository.findById(matchId).orElseThrow();
        assertThat(savedMatch.getImportContentHash()).isEqualTo(hash1);
        assertThat(savedMatch.getSourceSite()).isEqualTo("BackgammonGalaxy");
        assertThat(savedMatch.getExternalMatchId()).isEqualTo("54047135");
        assertThat(savedMatch.getUserWon()).isTrue();
        assertThat(gameRepository.findByMatchIdOrderByGameNumberAsc(matchId)).hasSize(6);

        UserMatchResultEntity len7 = resultRepository.findByUserIdAndMatchLength(USER_ID, 7).orElseThrow();
        assertThat(len7.getMatchesPlayed()).isEqualTo(1);
        assertThat(len7.getMatchesWon()).isEqualTo(1);
        assertThat(len7.getMatchesLost()).isEqualTo(0);
        assertThat(len7.getGamesPlayed()).isEqualTo(6);
        assertThat(len7.getGamesWon()).isEqualTo(5);
        assertThat(len7.getGamesLost()).isEqualTo(1);

        // User-facing history and results APIs expose the imported match
        mockMvc.perform(get("/api/matches")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(matchId));

        mockMvc.perform(get("/api/matches/{id}/games", matchId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(6));

        mockMvc.perform(get("/api/results")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overall.matchesPlayed").value(1))
                .andExpect(jsonPath("$.overall.matchesWon").value(1))
                .andExpect(jsonPath("$.overall.gamesPlayed").value(6));

        // Exists check now returns true
        mockMvc.perform(get("/api/imports/mat/exists")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + SYSTEM_TOKEN)
                        .param("contentHash", hash1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alreadyImported").value(true))
                .andExpect(jsonPath("$.existingMatchId").value(matchId));

        // Duplicate 1: exact same content -> 409 Conflict
        mockMvc.perform(post("/api/imports/mat")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + SYSTEM_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "filename", file1,
                                "content", content1,
                                "targetUserId", USER_ID,
                                "targetUsername", "alice"
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value("ALREADY_IMPORTED"))
                .andExpect(jsonPath("$.existingMatchId").value(matchId));

        // Duplicate 2: CRLF line endings -> same normalized hash -> 409 Conflict
        String crlfContent = content1.replace("\r\n", "\n").replace("\n", "\r\n");
        mockMvc.perform(post("/api/imports/mat")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + SYSTEM_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "filename", file1,
                                "content", crlfContent,
                                "targetUserId", USER_ID,
                                "targetUsername", "alice"
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value("ALREADY_IMPORTED"));

        // Duplicate 3: modified comment line, same (Site, Match ID) -> 409 Conflict
        String modifiedComment = content1 + "\n; [Extra \"note\"]\n";
        mockMvc.perform(post("/api/imports/mat")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + SYSTEM_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "filename", "renamed.mat",
                                "content", modifiedComment,
                                "targetUserId", USER_ID,
                                "targetUsername", "alice"
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value("ALREADY_IMPORTED"));

        // Results must remain unchanged after all duplicate attempts
        UserMatchResultEntity len7After = resultRepository.findByUserIdAndMatchLength(USER_ID, 7).orElseThrow();
        assertThat(len7After.getMatchesPlayed()).isEqualTo(1);
        assertThat(len7After.getGamesPlayed()).isEqualTo(6);

        // Import two more matches (1-pt and 5-pt) to verify multi-length aggregation
        String contentGior = Files.readString(resolveExternalMat("daison_gior60_22122026_54076825.mat"), StandardCharsets.UTF_8);
        mockMvc.perform(post("/api/imports/mat")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + SYSTEM_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "filename", "daison_gior60_22122026_54076825.mat",
                                "content", contentGior,
                                "playerName", "daison",
                                "targetUserId", USER_ID,
                                "targetUsername", "alice"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userWon").value(false));

        String contentSina = Files.readString(resolveExternalMat("daison_sinataghilou_22122026_54159070.mat"), StandardCharsets.UTF_8);
        mockMvc.perform(post("/api/imports/mat")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + SYSTEM_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "filename", "daison_sinataghilou_22122026_54159070.mat",
                                "content", contentSina,
                                "playerName", "daison",
                                "targetUserId", USER_ID,
                                "targetUsername", "alice"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userWon").value(false));

        MvcResult resultsRes = mockMvc.perform(get("/api/results")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER_TOKEN))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode overall = objectMapper.readTree(resultsRes.getResponse().getContentAsString()).get("overall");
        assertThat(overall.get("matchesPlayed").asInt()).isEqualTo(3);
        assertThat(overall.get("matchesWon").asInt()).isEqualTo(1);
        assertThat(overall.get("matchesLost").asInt()).isEqualTo(2);
    }

    @Test
    void detectsDuplicateAgainstExistingInAppMatchId() throws Exception {
        MvcResult created = mockMvc.perform(post("/api/games")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"gameMode\":\"TWO_PLAYER\",\"matchLength\":1}"))
                .andExpect(status().isCreated())
                .andReturn();
        String existingId = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText();

        String matWithSameId = """
                ; [Site "Backgammon"]
                ; [Match ID "%s"]
                ; [Player 1 "White"]
                ; [Player 2 "Black"]

                1 point match

                 Game 1
                 White : 0                       Black : 0
                  1) 31: 8/5 6/5
                      Wins 1 point and the match
                """.formatted(existingId);

        mockMvc.perform(post("/api/imports/mat")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + SYSTEM_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "filename", "existing.mat",
                                "content", matWithSameId
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value("ALREADY_IMPORTED"))
                .andExpect(jsonPath("$.existingMatchId").value(existingId));
    }
}
