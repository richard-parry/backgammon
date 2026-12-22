package com.backgammon.persistence;

import com.backgammon.persistence.entity.UserMatchResultEntity;
import com.backgammon.persistence.repository.GameRepository;
import com.backgammon.persistence.repository.MatchRepository;
import com.backgammon.persistence.repository.UserMatchResultRepository;
import com.backgammon.security.TestJwtHelper;
import com.backgammon.service.GameService;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "backgammon.games-log-dir=target/test-games-persistence",
        "spring.datasource.url=jdbc:h2:mem:persistenceintegrationtest;DB_CLOSE_DELAY=-1"
})
class GamePersistenceIntegrationTest {

    private static final String USER1_ID = "user-1";
    private static final String USER1_TOKEN = TestJwtHelper.validToken(USER1_ID, "alice");
    private static final String USER2_TOKEN = TestJwtHelper.validToken("user-2", "bob");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameService gameService;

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

    private static MockHttpServletRequestBuilder asUser(MockHttpServletRequestBuilder req, String token) {
        return req.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    @Test
    void unauthenticatedHistoryAndResultsRequestsReturnUnauthorized() throws Exception {
        mockMvc.perform(get("/api/matches"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/matches/some-id"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/matches/some-id/games"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/results"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void savesMatchesGamesAndResultsBrokenDownByMatchLengthAndIsolatesUsers() throws Exception {
        // 1) 1-point match: complete White turn, Black resigns -> White wins 1-0
        String onePtMatchId = createMatch(USER1_TOKEN, "TWO_PLAYER", 1);
        completeWhiteTurn(USER1_TOKEN, onePtMatchId);
        mockMvc.perform(asUser(post("/api/games/{id}/resign", onePtMatchId), USER1_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"points\": 1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FINISHED"))
                .andExpect(jsonPath("$.winner").value("WHITE"));

        // 2) 5-point match: Game 1 Black wins 1 pt via double drop, Game 2 White wins 5 pts via Black resign -> match FINISHED
        String fivePtMatchId = createMatch(USER1_TOKEN, "TWO_PLAYER", 5);
        completeWhiteTurn(USER1_TOKEN, fivePtMatchId);
        mockMvc.perform(asUser(post("/api/games/{id}/double", fivePtMatchId), USER1_TOKEN))
                .andExpect(status().isOk());
        mockMvc.perform(asUser(post("/api/games/{id}/double/respond", fivePtMatchId), USER1_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accept\": false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("GAME_OVER"))
                .andExpect(jsonPath("$.blackScore").value(1));

        mockMvc.perform(asUser(post("/api/games/{id}/next-game", fivePtMatchId), USER1_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameNumber").value(2));

        completeWhiteTurn(USER1_TOKEN, fivePtMatchId);
        mockMvc.perform(asUser(post("/api/games/{id}/resign", fivePtMatchId), USER1_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"points\": 5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FINISHED"))
                .andExpect(jsonPath("$.winner").value("WHITE"))
                .andExpect(jsonPath("$.whiteScore").value(5));

        // Verify UserMatchResultRepository rows directly
        UserMatchResultEntity len1Row = resultRepository.findByUserIdAndMatchLength(USER1_ID, 1).orElseThrow();
        assertThat(len1Row.getMatchesPlayed()).isEqualTo(1);
        assertThat(len1Row.getMatchesWon()).isEqualTo(1);
        assertThat(len1Row.getMatchesLost()).isEqualTo(0);
        assertThat(len1Row.getGamesPlayed()).isEqualTo(1);
        assertThat(len1Row.getGamesWon()).isEqualTo(1);
        assertThat(len1Row.getGamesLost()).isEqualTo(0);
        assertThat(len1Row.getPointsScored()).isEqualTo(1);
        assertThat(len1Row.getPointsConceded()).isEqualTo(0);

        UserMatchResultEntity len5Row = resultRepository.findByUserIdAndMatchLength(USER1_ID, 5).orElseThrow();
        assertThat(len5Row.getMatchesPlayed()).isEqualTo(1);
        assertThat(len5Row.getMatchesWon()).isEqualTo(1);
        assertThat(len5Row.getMatchesLost()).isEqualTo(0);
        assertThat(len5Row.getGamesPlayed()).isEqualTo(2);
        assertThat(len5Row.getGamesWon()).isEqualTo(1);
        assertThat(len5Row.getGamesLost()).isEqualTo(1);
        assertThat(len5Row.getPointsScored()).isEqualTo(5);
        assertThat(len5Row.getPointsConceded()).isEqualTo(1);

        // Verify GET /api/results returns both breakdowns and combined overall totals
        mockMvc.perform(asUser(get("/api/results"), USER1_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(USER1_ID))
                .andExpect(jsonPath("$.overall.matchesPlayed").value(2))
                .andExpect(jsonPath("$.overall.matchesWon").value(2))
                .andExpect(jsonPath("$.overall.matchesLost").value(0))
                .andExpect(jsonPath("$.overall.gamesPlayed").value(3))
                .andExpect(jsonPath("$.overall.gamesWon").value(2))
                .andExpect(jsonPath("$.overall.gamesLost").value(1))
                .andExpect(jsonPath("$.overall.pointsScored").value(6))
                .andExpect(jsonPath("$.overall.pointsConceded").value(1))
                .andExpect(jsonPath("$.byMatchLength.length()").value(2))
                .andExpect(jsonPath("$.byMatchLength[0].matchLength").value(1))
                .andExpect(jsonPath("$.byMatchLength[1].matchLength").value(5));

        // Verify GET /api/matches, /api/matches/{id}, and /api/matches/{id}/games
        mockMvc.perform(asUser(get("/api/matches"), USER1_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        mockMvc.perform(asUser(get("/api/matches").param("matchLength", "5").param("status", "FINISHED"), USER1_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(fivePtMatchId));

        MvcResult detailRes = mockMvc.perform(asUser(get("/api/matches/{id}", fivePtMatchId), USER1_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.match.id").value(fivePtMatchId))
                .andExpect(jsonPath("$.match.gamesPlayed").value(2))
                .andExpect(jsonPath("$.games.length()").value(2))
                .andExpect(jsonPath("$.games[0].winType").value("DOUBLE_DROP"))
                .andExpect(jsonPath("$.games[1].winType").value("RESIGN"))
                .andReturn();
        String matTranscript = objectMapper.readTree(detailRes.getResponse().getContentAsString())
                .get("matTranscript").asText();
        assertThat(matTranscript).contains("5 point match");

        mockMvc.perform(asUser(get("/api/matches/{id}/games", fivePtMatchId), USER1_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].gameNumber").value(1))
                .andExpect(jsonPath("$[0].winner").value("BLACK"))
                .andExpect(jsonPath("$[1].gameNumber").value(2))
                .andExpect(jsonPath("$[1].winner").value("WHITE"));

        // Verify user isolation: user-2 cannot see user-1's matches or games and has empty results
        mockMvc.perform(asUser(get("/api/games/{id}", fivePtMatchId), USER2_TOKEN))
                .andExpect(status().isNotFound());
        mockMvc.perform(asUser(get("/api/matches/{id}", fivePtMatchId), USER2_TOKEN))
                .andExpect(status().isNotFound());
        mockMvc.perform(asUser(get("/api/matches/{id}/games", fivePtMatchId), USER2_TOKEN))
                .andExpect(status().isNotFound());
        mockMvc.perform(asUser(get("/api/matches"), USER2_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(asUser(get("/api/results"), USER2_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overall.matchesPlayed").value(0))
                .andExpect(jsonPath("$.byMatchLength.length()").value(0));
    }

    @Test
    void reloadsPersistedMatchAfterCacheEvictionAndContinuesPlay() throws Exception {
        String matchId = createMatch(USER1_TOKEN, "TWO_PLAYER", 3);
        completeWhiteTurn(USER1_TOKEN, matchId);

        // Simulate restart by evicting from in-memory map
        gameService.evictSession(matchId);

        mockMvc.perform(asUser(get("/api/games/{id}", matchId), USER1_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(matchId))
                .andExpect(jsonPath("$.matchLength").value(3))
                .andExpect(jsonPath("$.currentTurn").value("BLACK"))
                .andExpect(jsonPath("$.status").value("WAITING_FOR_ROLL"));

        // Continuing play works seamlessly
        mockMvc.perform(asUser(post("/api/games/{id}/roll", matchId), USER1_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentTurn").value("BLACK"));
    }

    @Test
    void resetGameCleansStaleGamesAndRecalculatesUserResults() throws Exception {
        String matchId = createMatch(USER1_TOKEN, "TWO_PLAYER", 3);
        completeWhiteTurn(USER1_TOKEN, matchId);

        // Black drops double -> Game 1 complete (1-0)
        mockMvc.perform(asUser(post("/api/games/{id}/double", matchId), USER1_TOKEN))
                .andExpect(status().isOk());
        mockMvc.perform(asUser(post("/api/games/{id}/double/respond", matchId), USER1_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accept\": false}"))
                .andExpect(status().isOk());
        mockMvc.perform(asUser(post("/api/games/{id}/next-game", matchId), USER1_TOKEN))
                .andExpect(status().isOk());

        assertThat(gameRepository.findByMatchIdOrderByGameNumberAsc(matchId)).hasSize(2);
        UserMatchResultEntity beforeReset = resultRepository.findByUserIdAndMatchLength(USER1_ID, 3).orElseThrow();
        assertThat(beforeReset.getGamesPlayed()).isEqualTo(1);
        assertThat(beforeReset.getGamesLost()).isEqualTo(1);

        // Reset match -> stale Game 2 deleted, Game 1 back to IN_PROGRESS, results recalculated to 0
        mockMvc.perform(asUser(post("/api/games/{id}/reset", matchId), USER1_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameNumber").value(1))
                .andExpect(jsonPath("$.whiteScore").value(0))
                .andExpect(jsonPath("$.blackScore").value(0));

        assertThat(gameRepository.findByMatchIdOrderByGameNumberAsc(matchId)).hasSize(1);
        assertThat(gameRepository.findByMatchIdOrderByGameNumberAsc(matchId).get(0).getStatus()).isEqualTo("IN_PROGRESS");

        UserMatchResultEntity afterReset = resultRepository.findByUserIdAndMatchLength(USER1_ID, 3).orElseThrow();
        assertThat(afterReset.getMatchesPlayed()).isEqualTo(0);
        assertThat(afterReset.getGamesPlayed()).isEqualTo(0);
        assertThat(afterReset.getGamesLost()).isEqualTo(0);
        assertThat(afterReset.getPointsConceded()).isEqualTo(0);
    }

    private String createMatch(String token, String mode, int matchLength) throws Exception {
        String body = objectMapper.writeValueAsString(
                Map.of("gameMode", mode, "cpuLevel", "INTERMEDIATE", "matchLength", matchLength)
        );
        MvcResult created = mockMvc.perform(asUser(post("/api/games"), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText();
    }

    private void completeWhiteTurn(String token, String gameId) throws Exception {
        MvcResult rolled = mockMvc.perform(asUser(post("/api/games/{id}/roll", gameId), token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode state = objectMapper.readTree(rolled.getResponse().getContentAsString());

        int guard = 0;
        while ("WHITE".equals(state.get("currentTurn").asText())
                && "WAITING_FOR_MOVE".equals(state.get("status").asText())
                && guard < 10) {
            JsonNode move = state.get("legalMoves").get(0);
            String moveBody = objectMapper.writeValueAsString(
                    Map.of("fromPoint", move.get("fromPoint").asInt(), "toPoint", move.get("toPoint").asInt())
            );
            MvcResult moved = mockMvc.perform(asUser(post("/api/games/{id}/move", gameId), token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(moveBody))
                    .andExpect(status().isOk())
                    .andReturn();
            state = objectMapper.readTree(moved.getResponse().getContentAsString());
            guard++;
        }
        if ("WAITING_FOR_CONFIRM".equals(state.get("status").asText())) {
            MvcResult confirmed = mockMvc.perform(asUser(post("/api/games/{id}/confirm", gameId), token))
                    .andExpect(status().isOk())
                    .andReturn();
            state = objectMapper.readTree(confirmed.getResponse().getContentAsString());
        }
        assertThat(state.get("currentTurn").asText()).isEqualTo("BLACK");
    }
}
