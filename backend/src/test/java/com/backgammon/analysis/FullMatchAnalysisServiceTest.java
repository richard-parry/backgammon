package com.backgammon.analysis;

import com.backgammon.analysis.MatchAnalysisModels.CubeAnalysisDto;
import com.backgammon.gnubg.GnuBgEngine;
import com.backgammon.model.Player;
import com.backgammon.persistence.entity.MatchEntity;
import com.backgammon.persistence.repository.GameRepository;
import com.backgammon.persistence.repository.MatchRepository;
import com.backgammon.persistence.repository.UserMatchResultRepository;
import com.backgammon.security.TestJwtHelper;
import com.backgammon.strategy.BoardSnapshot;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "backgammon.games-log-dir=target/test-games-full-analysis",
        "spring.datasource.url=jdbc:h2:mem:fullmatchanalysistest;DB_CLOSE_DELAY=-1"
})
class FullMatchAnalysisServiceTest {

    private static final String SYSTEM_TOKEN = TestJwtHelper.validSystemToken("sys-1", "system-importer");
    private static final String USER1_ID = "user-daison";
    private static final String USER1_TOKEN = TestJwtHelper.validToken(USER1_ID, "daison");
    private static final String USER2_TOKEN = TestJwtHelper.validToken("user-other", "other");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GnuBgEngine gnuBgEngine;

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

    private static BoardSnapshot startingBoard() {
        int[] pts = new int[24];
        pts[23] = 2;
        pts[12] = 5;
        pts[7] = 3;
        pts[5] = 5;
        pts[0] = -2;
        pts[11] = -5;
        pts[16] = -3;
        pts[18] = -5;
        return new BoardSnapshot(pts, 0, 0, 0, 0);
    }

    private String importFixture(String filename) throws Exception {
        URL url = FullMatchAnalysisServiceTest.class.getResource("/mat-fixtures/external-games/" + filename);
        assertThat(url).isNotNull();
        String content = Files.readString(Path.of(url.toURI()), StandardCharsets.UTF_8);

        MvcResult res = mockMvc.perform(post("/api/imports/mat")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + SYSTEM_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "filename", filename,
                                "content", content,
                                "targetUserId", USER1_ID,
                                "targetUsername", "daison",
                                "playerName", "daison"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("matchId").asText();
    }

    @Test
    void cubeEvaluatorHandlesStartingPositionUnavailableStatesAndResponses() {
        BoardSnapshot start = startingBoard();

        // Starting position: centered cube available, No Double is best
        CubeAnalysisDto startCube = CubeAnalysisEvaluator.evaluatePreRollCube(
                gnuBgEngine, start, Player.WHITE, 7, 0, 0, 1, null, false, false, false
        );
        assertThat(startCube.cubeAvailable()).isTrue();
        assertThat(startCube.bestAction()).isEqualTo("No Double");
        assertThat(startCube.equityLoss()).isEqualTo(0.0);
        assertThat(startCube.options()).hasSize(3);

        // 1-point match: cube unavailable
        CubeAnalysisDto onePt = CubeAnalysisEvaluator.evaluatePreRollCube(
                gnuBgEngine, start, Player.WHITE, 1, 0, 0, 1, null, false, false, false
        );
        assertThat(onePt.cubeAvailable()).isFalse();
        assertThat(onePt.unavailableReason()).contains("1-point");

        // Crawford game: cube unavailable
        CubeAnalysisDto crawford = CubeAnalysisEvaluator.evaluatePreRollCube(
                gnuBgEngine, start, Player.WHITE, 7, 6, 0, 1, null, true, false, false
        );
        assertThat(crawford.cubeAvailable()).isFalse();
        assertThat(crawford.unavailableReason()).contains("Crawford");

        // Opponent owns cube: cube unavailable
        CubeAnalysisDto oppOwned = CubeAnalysisEvaluator.evaluatePreRollCube(
                gnuBgEngine, start, Player.WHITE, 7, 0, 0, 2, Player.BLACK, false, false, false
        );
        assertThat(oppOwned.cubeAvailable()).isFalse();
        assertThat(oppOwned.unavailableReason()).contains("Opponent");

        // Take vs Pass on a clear race lead (White way ahead: 30 pips vs Black 75 pips)
        int[] racePts = new int[24];
        racePts[0] = 5;
        racePts[1] = 5;
        racePts[2] = 5;
        racePts[18] = -5;
        racePts[19] = -5;
        racePts[20] = -5;
        BoardSnapshot lostRace = new BoardSnapshot(racePts, 0, 0, 0, 0);
        // White has almost won; Black facing double should Pass
        CubeAnalysisDto dropEval = CubeAnalysisEvaluator.evaluateDoubleResponse(
                gnuBgEngine, lostRace, Player.WHITE, 7, 0, 0, 1, true
        );
        assertThat(dropEval.options()).hasSize(2);
        assertThat(dropEval.bestAction()).isEqualTo("Pass");
        assertThat(dropEval.isBlunder()).isTrue();
    }

    @Test
    void analyzesImportedMatchPersistsPrSupportsStarExportTurnDetailAndUserIsolation() throws Exception {
        String matchId = importFixture("daison_inak28_22122026_54255986.mat");

        // List with hasMoves=true returns extended metadata
        mockMvc.perform(get("/api/matches")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER1_TOKEN)
                        .param("hasMoves", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(matchId))
                .andExpect(jsonPath("$[0].player1Name").value("inak28"))
                .andExpect(jsonPath("$[0].player2Name").value("daison"))
                .andExpect(jsonPath("$[0].userPerspective").value("BLACK"))
                .andExpect(jsonPath("$[0].sourceSite").value("BackgammonGalaxy"))
                .andExpect(jsonPath("$[0].starred").value(false));

        // Toggle star & filter starred=true
        mockMvc.perform(patch("/api/matches/{id}/star", matchId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER1_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.starred").value(true));

        mockMvc.perform(get("/api/matches")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER1_TOKEN)
                        .param("starred", "true")
                        .param("hasMoves", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        // Export .mat
        mockMvc.perform(get("/api/matches/{id}/export/mat", matchId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER1_TOKEN))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, org.hamcrest.Matchers.containsString(".mat")))
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).contains("7 point match"));

        // Full match analysis (0-ply)
        MvcResult analysisRes = mockMvc.perform(get("/api/matches/{id}/analysis", matchId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER1_TOKEN)
                        .param("plies", "0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matchId").value(matchId))
                .andExpect(jsonPath("$.starred").value(true))
                .andExpect(jsonPath("$.whiteStats.name").value("inak28"))
                .andExpect(jsonPath("$.blackStats.name").value("daison"))
                .andExpect(jsonPath("$.games.length()").value(3))
                .andReturn();

        JsonNode root = objectMapper.readTree(analysisRes.getResponse().getContentAsString());
        assertThat(root.get("games").get(0).get("moves").size()).isGreaterThan(10);
        assertThat(root.get("whiteStats").get("pr").asDouble()).isGreaterThanOrEqualTo(0.0);
        assertThat(root.get("blackStats").get("pr").asDouble()).isGreaterThanOrEqualTo(0.0);

        // Verify PRs persisted onto MatchEntity
        MatchEntity updated = matchRepository.findById(matchId).orElseThrow();
        assertThat(updated.getWhitePr()).isNotNull();
        assertThat(updated.getBlackPr()).isNotNull();
        assertThat(updated.isStarred()).isTrue();

        // Single-turn 1-ply detail with coach explanation
        JsonNode firstMove = root.get("games").get(0).get("moves").get(0);
        int gameNum = firstMove.get("gameNumber").asInt();
        int eventIdx = firstMove.get("eventIndex").asInt();

        mockMvc.perform(get("/api/matches/{id}/analysis/turn", matchId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER1_TOKEN)
                        .param("gameNumber", String.valueOf(gameNum))
                        .param("eventIndex", String.valueOf(eventIdx))
                        .param("plies", "1")
                        .param("includeExplanation", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plies").value(1))
                .andExpect(jsonPath("$.explanation.summary").isNotEmpty())
                .andExpect(jsonPath("$.cubeAnalysis.options.length()").value(3));

        // User isolation checks
        mockMvc.perform(get("/api/matches/{id}/analysis", matchId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER2_TOKEN))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch("/api/matches/{id}/star", matchId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER2_TOKEN))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/matches/{id}/export/mat", matchId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER2_TOKEN))
                .andExpect(status().isNotFound());
    }

    @Test
    void paginatesMatchHistoryWithFiltersAndDeterministicOrdering() throws Exception {
        String m1 = importFixture("daison_inak28_22122026_54255986.mat");
        String m2 = importFixture("daison_gior60_22122026_54076825.mat");
        String m3 = importFixture("daison_delphipool_22122026_54064646.mat");

        // Star one match to verify starred filter
        mockMvc.perform(patch("/api/matches/{id}/star", m2)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER1_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.starred").value(true));

        // Page 0 (size 2)
        MvcResult page0Res = mockMvc.perform(get("/api/matches/page")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER1_TOKEN)
                        .param("page", "0")
                        .param("size", "2")
                        .param("hasMoves", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andReturn();
        JsonNode p0 = objectMapper.readTree(page0Res.getResponse().getContentAsString());
        assertThat(p0.get("availableMatchLengths").size()).isGreaterThanOrEqualTo(1);
        java.util.Set<String> seenIds = new java.util.HashSet<>();
        p0.get("items").forEach(n -> seenIds.add(n.get("id").asText()));

        // Page 1 (size 2) - remaining 1 item, zero overlap
        MvcResult page1Res = mockMvc.perform(get("/api/matches/page")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER1_TOKEN)
                        .param("page", "1")
                        .param("size", "2")
                        .param("hasMoves", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.hasMore").value(false))
                .andReturn();
        JsonNode p1 = objectMapper.readTree(page1Res.getResponse().getContentAsString());
        String p1Id = p1.get("items").get(0).get("id").asText();
        assertThat(seenIds).doesNotContain(p1Id);
        seenIds.add(p1Id);
        assertThat(seenIds).containsExactlyInAnyOrder(m1, m2, m3);

        // Source filters
        mockMvc.perform(get("/api/matches/page")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER1_TOKEN)
                        .param("source", "IMPORTED")
                        .param("hasMoves", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));

        mockMvc.perform(get("/api/matches/page")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER1_TOKEN)
                        .param("source", "ONE_PLAYER")
                        .param("hasMoves", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // Starred filter
        mockMvc.perform(get("/api/matches/page")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER1_TOKEN)
                        .param("starred", "true")
                        .param("hasMoves", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(m2));

        // Match length filter
        int m1Length = matchRepository.findById(m1).orElseThrow().getMatchLength();
        long expectedCount = matchRepository.findAll().stream()
                .filter(m -> m.getMatchLength() == m1Length)
                .count();
        mockMvc.perform(get("/api/matches/page")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER1_TOKEN)
                        .param("matchLength", String.valueOf(m1Length))
                        .param("hasMoves", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(expectedCount));

        // User isolation
        mockMvc.perform(get("/api/matches/page")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + USER2_TOKEN)
                        .param("hasMoves", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.items.length()").value(0));
    }
}
