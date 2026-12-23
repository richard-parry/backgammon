package com.backgammon.controller;

import com.backgammon.logging.MatchLogger;
import com.backgammon.security.TestJwtHelper;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "backgammon.games-log-dir=target/test-games",
        "spring.datasource.url=jdbc:h2:mem:gamecontrollertest;DB_CLOSE_DELAY=-1"
})
class GameControllerTest {

    private static final String TEST_TOKEN = TestJwtHelper.validToken("test-user-id", "testuser");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MatchLogger matchLogger;

    private static MockHttpServletRequestBuilder withAuth(MockHttpServletRequestBuilder requestBuilder) {
        return requestBuilder.header(HttpHeaders.AUTHORIZATION, "Bearer " + TEST_TOKEN);
    }

    @Test
    void unauthenticatedRequestsAreRejectedWithUnauthorized() throws Exception {
        mockMvc.perform(post("/api/games"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Authentication required."));

        mockMvc.perform(get("/api/games/abc"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Authentication required."));

        mockMvc.perform(get("/api/games/gemini/status"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Authentication required."));

        mockMvc.perform(post("/api/client-logs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"test\",\"errorMessage\":\"boom\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Authentication required."));

        mockMvc.perform(get("/h2-console"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void malformedTamperedAndExpiredTokensAreRejectedWithUnauthorized() throws Exception {
        mockMvc.perform(get("/api/games/gemini/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Authentication required."));

        mockMvc.perform(get("/api/games/gemini/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwtHelper.wronglySignedToken("u1", "alice")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Authentication required."));

        mockMvc.perform(get("/api/games/gemini/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwtHelper.expiredToken("u1", "alice")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Authentication required."));
    }

    @Test
    void corsPreflightOptionsRequestIsPermitted() throws Exception {
        mockMvc.perform(options("/api/games")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization,Content-Type"))
                .andExpect(status().isOk());
    }

    @Test
    void createRollAndMoveLifecycle() throws Exception {
        MvcResult created = mockMvc.perform(withAuth(post("/api/games")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("WAITING_FOR_ROLL"))
                .andExpect(jsonPath("$.currentTurn").value("WHITE"))
                .andReturn();

        String gameId = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("id").asText();

        mockMvc.perform(withAuth(get("/api/games/{id}", gameId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(gameId));

        MvcResult rolled = mockMvc.perform(withAuth(post("/api/games/{id}/roll", gameId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WAITING_FOR_MOVE"))
                .andReturn();

        JsonNode rolledJson = objectMapper.readTree(rolled.getResponse().getContentAsString());
        JsonNode firstMove = rolledJson.get("legalMoves").get(0);
        assertThat(firstMove).isNotNull();

        String moveBody = objectMapper.writeValueAsString(
                java.util.Map.of(
                        "fromPoint", firstMove.get("fromPoint").asInt(),
                        "toPoint", firstMove.get("toPoint").asInt()
                )
        );

        mockMvc.perform(withAuth(post("/api/games/{id}/move", gameId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(moveBody))
                .andExpect(status().isOk());

        mockMvc.perform(withAuth(post("/api/games/{id}/reset", gameId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WAITING_FOR_ROLL"));
    }

    @Test
    void unknownGameReturnsNotFound() throws Exception {
        mockMvc.perform(withAuth(get("/api/games/does-not-exist")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void onePlayerModeGuardsHumanTurnAndExecutesCpuTurn() throws Exception {
        String createBody = objectMapper.writeValueAsString(
                java.util.Map.of("gameMode", "ONE_PLAYER", "cpuLevel", "ADVANCED")
        );
        MvcResult created = mockMvc.perform(withAuth(post("/api/games"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.gameMode").value("ONE_PLAYER"))
                .andExpect(jsonPath("$.cpuLevel").value("ADVANCED"))
                .andReturn();

        String gameId = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("id").asText();

        // Play White's turn to completion
        completeWhiteTurn(gameId);

        // Human cannot roll on CPU's turn
        mockMvc.perform(withAuth(post("/api/games/{id}/roll", gameId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("It is the CPU's turn."));

        // Execute full CPU turn
        MvcResult afterCpu = mockMvc.perform(withAuth(post("/api/games/{id}/cpu-turn", gameId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentTurn").value("WHITE"))
                .andReturn();

        JsonNode afterCpuJson = objectMapper.readTree(afterCpu.getResponse().getContentAsString());
        if (afterCpuJson.get("dice").size() > 0 && afterCpuJson.get("lastCpuStrategy").isTextual()) {
            assertThat(afterCpuJson.get("lastCpuStrategy").asText()).isNotBlank();
        }
    }

    @Test
    void onePlayerCpuStepExecutesRollAndMovesOneByOne() throws Exception {
        String createBody = objectMapper.writeValueAsString(
                java.util.Map.of("gameMode", "ONE_PLAYER", "cpuLevel", "EXPERT")
        );
        MvcResult created = mockMvc.perform(withAuth(post("/api/games"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andReturn();

        String gameId = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("id").asText();

        completeWhiteTurn(gameId);

        int steps = 0;
        String currentTurn = "BLACK";
        String status = "WAITING_FOR_ROLL";
        while ("BLACK".equals(currentTurn) && !"FINISHED".equals(status) && steps < 10) {
            MvcResult stepResult = mockMvc.perform(withAuth(post("/api/games/{id}/cpu-step", gameId)))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode stepJson = objectMapper.readTree(stepResult.getResponse().getContentAsString());
            currentTurn = stepJson.get("currentTurn").asText();
            status = stepJson.get("status").asText();
            steps++;
        }

        assertThat(steps).isGreaterThanOrEqualTo(1);
        assertThat(currentTurn).isEqualTo("WHITE");
    }

    @Test
    void updateSettingsSwitchesModeAndCpuLevel() throws Exception {
        MvcResult created = mockMvc.perform(withAuth(post("/api/games")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.gameMode").value("TWO_PLAYER"))
                .andReturn();

        String gameId = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("id").asText();

        String updateBody = objectMapper.writeValueAsString(
                java.util.Map.of("gameMode", "ONE_PLAYER", "cpuLevel", "BEGINNER")
        );
        mockMvc.perform(withAuth(put("/api/games/{id}/settings", gameId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameMode").value("ONE_PLAYER"))
                .andExpect(jsonPath("$.cpuLevel").value("BEGINNER"));
    }

    @Test
    void multiPointMatchDoublingAndNextGameLifecycle() throws Exception {
        String createBody = objectMapper.writeValueAsString(
                java.util.Map.of("gameMode", "TWO_PLAYER", "cpuLevel", "INTERMEDIATE", "matchLength", 5)
        );
        MvcResult created = mockMvc.perform(withAuth(post("/api/games"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.matchLength").value(5))
                .andExpect(jsonPath("$.cubeValue").value(1))
                .andExpect(jsonPath("$.canDouble").value(false))
                .andReturn();

        String gameId = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("id").asText();

        // Doubling before the very first roll is forbidden
        mockMvc.perform(withAuth(post("/api/games/{id}/double", gameId)))
                .andExpect(status().isBadRequest());

        // Before opening roll, matchLength can be changed
        String preStartBody = objectMapper.writeValueAsString(
                java.util.Map.of("gameMode", "TWO_PLAYER", "cpuLevel", "INTERMEDIATE", "matchLength", 7)
        );
        mockMvc.perform(withAuth(put("/api/games/{id}/settings", gameId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(preStartBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matchLength").value(7));

        // Complete opening turn so doubling is enabled and matchLength is locked
        completeWhiteTurn(gameId);

        // Changing matchLength after the match has started is rejected
        String midMatchBody = objectMapper.writeValueAsString(
                java.util.Map.of("gameMode", "TWO_PLAYER", "cpuLevel", "INTERMEDIATE", "matchLength", 3)
        );
        mockMvc.perform(withAuth(put("/api/games/{id}/settings", gameId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(midMatchBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Match length cannot be changed after a match has started."));

        // Offer double (Black) and accept (White)
        mockMvc.perform(withAuth(post("/api/games/{id}/double", gameId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WAITING_FOR_DOUBLE_RESPONSE"))
                .andExpect(jsonPath("$.doubleOfferedBy").value("BLACK"));

        mockMvc.perform(withAuth(post("/api/games/{id}/double/respond", gameId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accept\": true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WAITING_FOR_ROLL"))
                .andExpect(jsonPath("$.cubeValue").value(2))
                .andExpect(jsonPath("$.cubeOwner").value("WHITE"))
                .andExpect(jsonPath("$.canDouble").value(false));

        // Decline test on fresh 5-pt match after opening turn
        MvcResult freshCreated = mockMvc.perform(withAuth(post("/api/games"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andReturn();
        String freshId = objectMapper.readTree(freshCreated.getResponse().getContentAsString())
                .get("id").asText();

        completeWhiteTurn(freshId);

        mockMvc.perform(withAuth(post("/api/games/{id}/double", freshId)))
                .andExpect(status().isOk());

        mockMvc.perform(withAuth(post("/api/games/{id}/double/respond", freshId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accept\": false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("GAME_OVER"))
                .andExpect(jsonPath("$.blackScore").value(1))
                .andExpect(jsonPath("$.gameWinner").value("BLACK"));

        mockMvc.perform(withAuth(post("/api/games/{id}/next-game", freshId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WAITING_FOR_ROLL"))
                .andExpect(jsonPath("$.gameNumber").value(2))
                .andExpect(jsonPath("$.blackScore").value(1))
                .andExpect(jsonPath("$.canDouble").value(false));
    }

    @Test
    void onePlayerDoubleOfferIsAnsweredByCpuStep() throws Exception {
        String createBody = objectMapper.writeValueAsString(
                java.util.Map.of("gameMode", "ONE_PLAYER", "cpuLevel", "EXPERT", "matchLength", 5)
        );
        MvcResult created = mockMvc.perform(withAuth(post("/api/games"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.canDouble").value(false))
                .andReturn();

        String gameId = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("id").asText();

        // Advance past opening roll: White turn -> CPU turn -> back to White (now canDouble is true)
        completeWhiteTurn(gameId);
        mockMvc.perform(withAuth(post("/api/games/{id}/cpu-turn", gameId)))
                .andExpect(status().isOk());

        JsonNode stateAfterCpu = objectMapper.readTree(
                mockMvc.perform(withAuth(get("/api/games/{id}", gameId)))
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString()
        );
        // If CPU already offered a double, respond Accept first; otherwise White offers double directly
        if ("WAITING_FOR_DOUBLE_RESPONSE".equals(stateAfterCpu.get("status").asText())) {
            mockMvc.perform(withAuth(post("/api/games/{id}/double/respond", gameId))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"accept\": true}"))
                    .andExpect(status().isOk());
        } else {
            mockMvc.perform(withAuth(post("/api/games/{id}/double", gameId)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("WAITING_FOR_DOUBLE_RESPONSE"));

            // Human cannot respond when CPU must respond
            mockMvc.perform(withAuth(post("/api/games/{id}/double/respond", gameId))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"accept\": true}"))
                    .andExpect(status().isBadRequest());

            // CPU responds via cpu-step
            mockMvc.perform(withAuth(post("/api/games/{id}/cpu-step", gameId)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("WAITING_FOR_ROLL"))
                    .andExpect(jsonPath("$.cubeValue").value(2))
                    .andExpect(jsonPath("$.cubeOwner").value("BLACK"))
                    .andExpect(jsonPath("$.lastCpuStrategy").isNotEmpty());
        }
    }

    @Test
    void undoAndConfirmEndpointsWorkForHumanTurn() throws Exception {
        MvcResult created = mockMvc.perform(withAuth(post("/api/games")))
                .andExpect(status().isCreated())
                .andReturn();
        String gameId = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("id").asText();

        MvcResult rolled = mockMvc.perform(withAuth(post("/api/games/{id}/roll", gameId)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode state = objectMapper.readTree(rolled.getResponse().getContentAsString());

        JsonNode move = state.get("legalMoves").get(0);
        String moveBody = objectMapper.writeValueAsString(
                java.util.Map.of("fromPoint", move.get("fromPoint").asInt(), "toPoint", move.get("toPoint").asInt())
        );

        mockMvc.perform(withAuth(post("/api/games/{id}/move", gameId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(moveBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canUndo").value(true));

        MvcResult afterUndo = mockMvc.perform(withAuth(post("/api/games/{id}/undo", gameId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WAITING_FOR_MOVE"))
                .andExpect(jsonPath("$.canUndo").value(false))
                .andReturn();

        // Play out remaining dice and confirm turn
        JsonNode cur = objectMapper.readTree(afterUndo.getResponse().getContentAsString());
        int guard = 0;
        while ("WAITING_FOR_MOVE".equals(cur.get("status").asText()) && guard < 10) {
            JsonNode nextMove = cur.get("legalMoves").get(0);
            String nextBody = objectMapper.writeValueAsString(
                    java.util.Map.of("fromPoint", nextMove.get("fromPoint").asInt(), "toPoint", nextMove.get("toPoint").asInt())
            );
            cur = objectMapper.readTree(
                    mockMvc.perform(withAuth(post("/api/games/{id}/move", gameId))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(nextBody))
                            .andExpect(status().isOk())
                            .andReturn().getResponse().getContentAsString()
            );
            guard++;
        }
        mockMvc.perform(withAuth(post("/api/games/{id}/confirm", gameId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentTurn").value("BLACK"))
                .andExpect(jsonPath("$.status").value("WAITING_FOR_ROLL"));
    }

    @Test
    void clientLogsEndpointWritesToMatchLogAndFilterLogsHttpLifecycle() throws Exception {
        MvcResult created = mockMvc.perform(withAuth(post("/api/games")))
                .andExpect(status().isCreated())
                .andReturn();
        String gameId = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("id").asText();

        // Trigger a normal GET so ApiRequestLoggingFilter records HTTP_IN/HTTP_OUT into the match log
        mockMvc.perform(withAuth(get("/api/games/{id}", gameId)))
                .andExpect(status().isOk());

        String clientErrorBody = objectMapper.writeValueAsString(
                java.util.Map.of(
                        "gameId", gameId,
                        "action", "executeCpuStep",
                        "method", "POST",
                        "url", "/api/games/" + gameId + "/cpu-step",
                        "status", 502,
                        "errorName", "ApiError",
                        "errorMessage", "Proxy connection reset",
                        "durationMs", 820
                )
        );

        mockMvc.perform(withAuth(post("/api/client-logs"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(clientErrorBody))
                .andExpect(status().isNoContent());

        java.nio.file.Path logPath = matchLogger.getMatchLogPath(gameId).orElseThrow();
        String logContent = java.nio.file.Files.readString(logPath);
        assertThat(logContent).contains("[HTTP_IN]");
        assertThat(logContent).contains("[HTTP_OUT]");
        assertThat(logContent).contains("[CLIENT_ERROR]");
        assertThat(logContent).contains("Proxy connection reset");
    }

    @Test
    void analyzeAndExplainEndpointsWorkAfterConfirmedHumanTurnAndLogAnalysis() throws Exception {
        MvcResult created = mockMvc.perform(withAuth(post("/api/games")))
                .andExpect(status().isCreated())
                .andReturn();
        String gameId = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("id").asText();

        // No analysis available before first completed turn
        mockMvc.perform(withAuth(get("/api/games/{id}/analysis/latest", gameId)))
                .andExpect(status().isNoContent());

        completeWhiteTurn(gameId);

        MvcResult analyzed = mockMvc.perform(withAuth(post("/api/games/{id}/analyze", gameId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"blunderThreshold\": 0.08, \"plies\": 0, \"includeExplanation\": true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.engine").value("GNU Backgammon Neural Net"))
                .andExpect(jsonPath("$.bestMove.notation").exists())
                .andExpect(jsonPath("$.playedMove.notation").exists())
                .andExpect(jsonPath("$.topMoves").isArray())
                .andExpect(jsonPath("$.explanation.summary").exists())
                .andExpect(jsonPath("$.explanation.simple.race").exists())
                .andExpect(jsonPath("$.explanation.simple.board").exists())
                .andExpect(jsonPath("$.explanation.simple.threat").exists())
                .andReturn();

        JsonNode analysisJson = objectMapper.readTree(analyzed.getResponse().getContentAsString());
        assertThat(analysisJson.get("topMoves").size()).isGreaterThanOrEqualTo(1);

        // Latest analysis endpoint now returns 200 OK
        mockMvc.perform(withAuth(get("/api/games/{id}/analysis/latest", gameId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameId").value(gameId));

        // Explain endpoint returns structured coaching explanation
        mockMvc.perform(withAuth(post("/api/games/{id}/explain", gameId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary").isNotEmpty())
                .andExpect(jsonPath("$.provider").value("gnubg-coach"));

        java.nio.file.Path logPath = matchLogger.getMatchLogPath(gameId).orElseThrow();
        String logContent = java.nio.file.Files.readString(logPath);
        assertThat(logContent).contains("[ANALYSIS]");

        // Redo last confirmed human turn restores White's turn and logs [REDO_TURN]
        mockMvc.perform(withAuth(post("/api/games/{id}/redo-turn", gameId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentTurn").value("WHITE"))
                .andExpect(jsonPath("$.status").value("WAITING_FOR_MOVE"))
                .andExpect(jsonPath("$.canRedoTurn").value(false));

        String logAfterRedo = java.nio.file.Files.readString(logPath);
        assertThat(logAfterRedo).contains("[REDO_TURN]");
    }

    @Test
    void resignAndExportMatEndpointsWorkEndToEnd() throws Exception {
        String createBody = objectMapper.writeValueAsString(
                java.util.Map.of("gameMode", "TWO_PLAYER", "cpuLevel", "INTERMEDIATE", "matchLength", 5)
        );
        MvcResult created = mockMvc.perform(withAuth(post("/api/games"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.resignOptions").isArray())
                .andExpect(jsonPath("$.resignOptions[0].points").value(1))
                .andReturn();
        String gameId = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("id").asText();

        completeWhiteTurn(gameId);

        // Black resigns for 1 point -> White wins Game 1 (1-0)
        mockMvc.perform(withAuth(post("/api/games/{id}/resign", gameId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"points\": 1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("GAME_OVER"))
                .andExpect(jsonPath("$.gameWinner").value("WHITE"))
                .andExpect(jsonPath("$.whiteScore").value(1));

        // Export Jellyfish .mat file
        MvcResult exported = mockMvc.perform(withAuth(get("/api/games/{id}/export/mat", gameId)))
                .andExpect(status().isOk())
                .andReturn();
        String disposition = exported.getResponse().getHeader("Content-Disposition");
        assertThat(disposition).isNotNull().contains(".mat");
        String matBody = exported.getResponse().getContentAsString();
        assertThat(matBody).contains("5 point match");
        assertThat(matBody).contains(" Game 1");
        assertThat(matBody).contains("Wins 1 point");
    }

    @Test
    void onePlayerResignRejectsSingleWithHighGammonChanceAndAcceptsMatchResign() throws Exception {
        String createBody = objectMapper.writeValueAsString(
                java.util.Map.of("gameMode", "ONE_PLAYER", "cpuLevel", "EXPERT", "matchLength", 7)
        );
        MvcResult created = mockMvc.perform(withAuth(post("/api/games"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andReturn();
        String gameId = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("id").asText();

        // Opening board: Black has >10% gammon chance in a 7-point match -> CPU rejects 1-pt resign
        MvcResult rejected = mockMvc.perform(withAuth(post("/api/games/{id}/resign", gameId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"points\": 1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WAITING_FOR_ROLL"))
                .andExpect(jsonPath("$.blackScore").value(0))
                .andReturn();
        String msg = objectMapper.readTree(rejected.getResponse().getContentAsString())
                .get("lastMessage").asText();
        assertThat(msg).contains("CPU rejected resignation");

        java.nio.file.Path logPath = matchLogger.getMatchLogPath(gameId).orElseThrow();
        assertThat(java.nio.file.Files.readString(logPath)).contains("[RESIGN_REJECTED]");

        // Offering the full match (7 pts) is always accepted
        mockMvc.perform(withAuth(post("/api/games/{id}/resign", gameId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"points\": 7}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FINISHED"))
                .andExpect(jsonPath("$.winner").value("BLACK"))
                .andExpect(jsonPath("$.blackScore").value(7));
    }

    @Test
    void suggestEndpointReturnsRecommendationBeforePlayerMoves() throws Exception {
        MvcResult created = mockMvc.perform(withAuth(post("/api/games")))
                .andExpect(status().isCreated())
                .andReturn();
        String gameId = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("id").asText();

        // Before rolling dice, suggest returns 400
        mockMvc.perform(withAuth(post("/api/games/{id}/suggest", gameId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"plies\": 0}"))
                .andExpect(status().isBadRequest());

        // After rolling dice, suggest returns the top recommendation and reasons
        mockMvc.perform(withAuth(post("/api/games/{id}/roll", gameId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WAITING_FOR_MOVE"));

        mockMvc.perform(withAuth(post("/api/games/{id}/suggest", gameId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"plies\": 0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bestMove.notation").isNotEmpty())
                .andExpect(jsonPath("$.topMoves").isArray())
                .andExpect(jsonPath("$.summary").isNotEmpty())
                .andExpect(jsonPath("$.reasons").isArray())
                .andExpect(jsonPath("$.hints").isArray())
                .andExpect(jsonPath("$.hints[0]").isNotEmpty());
    }

    @Test
    void suggestDoubleEndpointReturnsTakePassHintsWhenDoublePending() throws Exception {
        String createBody = objectMapper.writeValueAsString(
                java.util.Map.of("gameMode", "TWO_PLAYER", "cpuLevel", "INTERMEDIATE", "matchLength", 5)
        );
        MvcResult created = mockMvc.perform(withAuth(post("/api/games"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andReturn();
        String gameId = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("id").asText();

        // No double pending -> 400
        mockMvc.perform(withAuth(post("/api/games/{id}/suggest-double", gameId)))
                .andExpect(status().isBadRequest());

        completeWhiteTurn(gameId);

        // Black offers a double -> White must respond
        mockMvc.perform(withAuth(post("/api/games/{id}/double", gameId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WAITING_FOR_DOUBLE_RESPONSE"));

        mockMvc.perform(withAuth(post("/api/games/{id}/suggest-double", gameId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.responder").value("WHITE"))
                .andExpect(jsonPath("$.offeredBy").value("BLACK"))
                .andExpect(jsonPath("$.currentCubeValue").value(1))
                .andExpect(jsonPath("$.proposedCubeValue").value(2))
                .andExpect(jsonPath("$.recommendedTake").isBoolean())
                .andExpect(jsonPath("$.hints").isArray())
                .andExpect(jsonPath("$.hints[0]").isNotEmpty())
                .andExpect(jsonPath("$.reasons").isArray())
                .andExpect(jsonPath("$.reasons[0]").isNotEmpty())
                .andExpect(jsonPath("$.summary").isNotEmpty());
    }

    @Test
    void studyReportAndGeminiStatusEndpointsWorkEndToEnd() throws Exception {
        mockMvc.perform(withAuth(get("/api/games/gemini/status")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultModel").value("gemini-4-hydrogen"))
                .andExpect(jsonPath("$.availableModels").isArray())
                .andExpect(jsonPath("$.availableModels[0]").value("gemini-4-hydrogen"));

        MvcResult created = mockMvc.perform(withAuth(post("/api/games")))
                .andExpect(status().isCreated())
                .andReturn();
        String gameId = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("id").asText();

        // Before any completed turns, study-report returns 400
        mockMvc.perform(withAuth(post("/api/games/{id}/study-report", gameId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        completeWhiteTurn(gameId);

        mockMvc.perform(withAuth(post("/api/games/{id}/study-report", gameId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"player\":\"WHITE\",\"model\":\"gemini-4-hydrogen\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameId").value(gameId))
                .andExpect(jsonPath("$.analyzedPlayer").value("WHITE"))
                .andExpect(jsonPath("$.stats.totalTurnsAnalyzed").value(1))
                .andExpect(jsonPath("$.keyMoments").isArray())
                .andExpect(jsonPath("$.studyPlan").isArray())
                .andExpect(jsonPath("$.matTranscript").isNotEmpty());

        // Multi-match range scopes work and populate trends + timeline
        mockMvc.perform(withAuth(post("/api/games/{id}/study-report", gameId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"player\":\"WHITE\",\"model\":\"gemini-4-hydrogen\",\"scope\":\"LAST_10\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scope").value("LAST_10"))
                .andExpect(jsonPath("$.matchesAnalyzed").isNumber())
                .andExpect(jsonPath("$.trends.overallDirection").isNotEmpty())
                .andExpect(jsonPath("$.matchTimeline").isArray());

        // Invalid FROM_DATE returns 400
        mockMvc.perform(withAuth(post("/api/games/{id}/study-report", gameId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"player\":\"WHITE\",\"scope\":\"FROM_DATE\",\"fromDate\":\"invalid\"}"))
                .andExpect(status().isBadRequest());

        java.nio.file.Path logPath = matchLogger.getMatchLogPath(gameId).orElseThrow();
        assertThat(java.nio.file.Files.readString(logPath)).contains("[STUDY_REPORT]");
    }

    private void completeWhiteTurn(String gameId) throws Exception {
        MvcResult rolled = mockMvc.perform(withAuth(post("/api/games/{id}/roll", gameId)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode state = objectMapper.readTree(rolled.getResponse().getContentAsString());

        int guard = 0;
        while ("WHITE".equals(state.get("currentTurn").asText())
                && "WAITING_FOR_MOVE".equals(state.get("status").asText())
                && guard < 10) {
            JsonNode move = state.get("legalMoves").get(0);
            String moveBody = objectMapper.writeValueAsString(
                    java.util.Map.of(
                            "fromPoint", move.get("fromPoint").asInt(),
                            "toPoint", move.get("toPoint").asInt()
                    )
            );
            MvcResult moved = mockMvc.perform(withAuth(post("/api/games/{id}/move", gameId))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(moveBody))
                    .andExpect(status().isOk())
                    .andReturn();
            state = objectMapper.readTree(moved.getResponse().getContentAsString());
            guard++;
        }
        if ("WAITING_FOR_CONFIRM".equals(state.get("status").asText())) {
            MvcResult confirmed = mockMvc.perform(withAuth(post("/api/games/{id}/confirm", gameId)))
                    .andExpect(status().isOk())
                    .andReturn();
            state = objectMapper.readTree(confirmed.getResponse().getContentAsString());
        }
        assertThat(state.get("currentTurn").asText()).isEqualTo("BLACK");
    }
}
