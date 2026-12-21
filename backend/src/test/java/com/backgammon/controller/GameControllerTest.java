package com.backgammon.controller;

import com.backgammon.logging.MatchLogger;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "backgammon.games-log-dir=target/test-games")
class GameControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MatchLogger matchLogger;

    @Test
    void createRollAndMoveLifecycle() throws Exception {
        MvcResult created = mockMvc.perform(post("/api/games"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("WAITING_FOR_ROLL"))
                .andExpect(jsonPath("$.currentTurn").value("WHITE"))
                .andReturn();

        String gameId = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("id").asText();

        mockMvc.perform(get("/api/games/{id}", gameId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(gameId));

        MvcResult rolled = mockMvc.perform(post("/api/games/{id}/roll", gameId))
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

        mockMvc.perform(post("/api/games/{id}/move", gameId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(moveBody))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/games/{id}/reset", gameId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WAITING_FOR_ROLL"));
    }

    @Test
    void unknownGameReturnsNotFound() throws Exception {
        mockMvc.perform(get("/api/games/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void onePlayerModeGuardsHumanTurnAndExecutesCpuTurn() throws Exception {
        String createBody = objectMapper.writeValueAsString(
                java.util.Map.of("gameMode", "ONE_PLAYER", "cpuLevel", "ADVANCED")
        );
        MvcResult created = mockMvc.perform(post("/api/games")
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
        mockMvc.perform(post("/api/games/{id}/roll", gameId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("It is the CPU's turn."));

        // Execute full CPU turn
        MvcResult afterCpu = mockMvc.perform(post("/api/games/{id}/cpu-turn", gameId))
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
        MvcResult created = mockMvc.perform(post("/api/games")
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
            MvcResult stepResult = mockMvc.perform(post("/api/games/{id}/cpu-step", gameId))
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
        MvcResult created = mockMvc.perform(post("/api/games"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.gameMode").value("TWO_PLAYER"))
                .andReturn();

        String gameId = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("id").asText();

        String updateBody = objectMapper.writeValueAsString(
                java.util.Map.of("gameMode", "ONE_PLAYER", "cpuLevel", "BEGINNER")
        );
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/games/{id}/settings", gameId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameMode").value("ONE_PLAYER"))
                .andExpect(jsonPath("$.cpuLevel").value("BEGINNER"));
    }

    @Test
    void strategiesEndpointReturnsLoadedCatalog() throws Exception {
        mockMvc.perform(get("/api/strategies"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.metadata.title").exists())
                .andExpect(jsonPath("$.openingBook['3-1']").exists())
                .andExpect(jsonPath("$.gamePlans.RUNNING").exists())
                .andExpect(jsonPath("$.levels.EXPERT").exists());
    }

    @Test
    void multiPointMatchDoublingAndNextGameLifecycle() throws Exception {
        String createBody = objectMapper.writeValueAsString(
                java.util.Map.of("gameMode", "TWO_PLAYER", "cpuLevel", "INTERMEDIATE", "matchLength", 5)
        );
        MvcResult created = mockMvc.perform(post("/api/games")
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
        mockMvc.perform(post("/api/games/{id}/double", gameId))
                .andExpect(status().isBadRequest());

        // Complete opening turn so doubling is enabled
        completeWhiteTurn(gameId);

        // Offer double (Black) and accept (White)
        mockMvc.perform(post("/api/games/{id}/double", gameId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WAITING_FOR_DOUBLE_RESPONSE"))
                .andExpect(jsonPath("$.doubleOfferedBy").value("BLACK"));

        mockMvc.perform(post("/api/games/{id}/double/respond", gameId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accept\": true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WAITING_FOR_ROLL"))
                .andExpect(jsonPath("$.cubeValue").value(2))
                .andExpect(jsonPath("$.cubeOwner").value("WHITE"))
                .andExpect(jsonPath("$.canDouble").value(false));

        // Update matchLength to 7 via settings endpoint
        String settingsBody = objectMapper.writeValueAsString(
                java.util.Map.of("gameMode", "TWO_PLAYER", "cpuLevel", "INTERMEDIATE", "matchLength", 7)
        );
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/games/{id}/settings", gameId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(settingsBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matchLength").value(7));

        // Decline test on fresh 5-pt match after opening turn
        MvcResult freshCreated = mockMvc.perform(post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andReturn();
        String freshId = objectMapper.readTree(freshCreated.getResponse().getContentAsString())
                .get("id").asText();

        completeWhiteTurn(freshId);

        mockMvc.perform(post("/api/games/{id}/double", freshId))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/games/{id}/double/respond", freshId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accept\": false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("GAME_OVER"))
                .andExpect(jsonPath("$.blackScore").value(1))
                .andExpect(jsonPath("$.gameWinner").value("BLACK"));

        mockMvc.perform(post("/api/games/{id}/next-game", freshId))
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
        MvcResult created = mockMvc.perform(post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.canDouble").value(false))
                .andReturn();

        String gameId = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("id").asText();

        // Advance past opening roll: White turn -> CPU turn -> back to White (now canDouble is true)
        completeWhiteTurn(gameId);
        mockMvc.perform(post("/api/games/{id}/cpu-turn", gameId))
                .andExpect(status().isOk());

        JsonNode stateAfterCpu = objectMapper.readTree(
                mockMvc.perform(get("/api/games/{id}", gameId))
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString()
        );
        // If CPU already offered a double, respond Accept first; otherwise White offers double directly
        if ("WAITING_FOR_DOUBLE_RESPONSE".equals(stateAfterCpu.get("status").asText())) {
            mockMvc.perform(post("/api/games/{id}/double/respond", gameId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"accept\": true}"))
                    .andExpect(status().isOk());
        } else {
            mockMvc.perform(post("/api/games/{id}/double", gameId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("WAITING_FOR_DOUBLE_RESPONSE"));

            // Human cannot respond when CPU must respond
            mockMvc.perform(post("/api/games/{id}/double/respond", gameId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"accept\": true}"))
                    .andExpect(status().isBadRequest());

            // CPU responds via cpu-step
            mockMvc.perform(post("/api/games/{id}/cpu-step", gameId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("WAITING_FOR_ROLL"))
                    .andExpect(jsonPath("$.cubeValue").value(2))
                    .andExpect(jsonPath("$.cubeOwner").value("BLACK"))
                    .andExpect(jsonPath("$.lastCpuStrategy").isNotEmpty());
        }
    }

    @Test
    void undoAndConfirmEndpointsWorkForHumanTurn() throws Exception {
        MvcResult created = mockMvc.perform(post("/api/games"))
                .andExpect(status().isCreated())
                .andReturn();
        String gameId = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("id").asText();

        MvcResult rolled = mockMvc.perform(post("/api/games/{id}/roll", gameId))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode state = objectMapper.readTree(rolled.getResponse().getContentAsString());

        JsonNode move = state.get("legalMoves").get(0);
        String moveBody = objectMapper.writeValueAsString(
                java.util.Map.of("fromPoint", move.get("fromPoint").asInt(), "toPoint", move.get("toPoint").asInt())
        );

        mockMvc.perform(post("/api/games/{id}/move", gameId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(moveBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canUndo").value(true));

        MvcResult afterUndo = mockMvc.perform(post("/api/games/{id}/undo", gameId))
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
                    mockMvc.perform(post("/api/games/{id}/move", gameId)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(nextBody))
                            .andExpect(status().isOk())
                            .andReturn().getResponse().getContentAsString()
            );
            guard++;
        }
        mockMvc.perform(post("/api/games/{id}/confirm", gameId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentTurn").value("BLACK"))
                .andExpect(jsonPath("$.status").value("WAITING_FOR_ROLL"));
    }

    @Test
    void clientLogsEndpointWritesToMatchLogAndFilterLogsHttpLifecycle() throws Exception {
        MvcResult created = mockMvc.perform(post("/api/games"))
                .andExpect(status().isCreated())
                .andReturn();
        String gameId = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("id").asText();

        // Trigger a normal GET so ApiRequestLoggingFilter records HTTP_IN/HTTP_OUT into the match log
        mockMvc.perform(get("/api/games/{id}", gameId))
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

        mockMvc.perform(post("/api/client-logs")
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

    private void completeWhiteTurn(String gameId) throws Exception {
        MvcResult rolled = mockMvc.perform(post("/api/games/{id}/roll", gameId))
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
            MvcResult moved = mockMvc.perform(post("/api/games/{id}/move", gameId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(moveBody))
                    .andExpect(status().isOk())
                    .andReturn();
            state = objectMapper.readTree(moved.getResponse().getContentAsString());
            guard++;
        }
        if ("WAITING_FOR_CONFIRM".equals(state.get("status").asText())) {
            MvcResult confirmed = mockMvc.perform(post("/api/games/{id}/confirm", gameId))
                    .andExpect(status().isOk())
                    .andReturn();
            state = objectMapper.readTree(confirmed.getResponse().getContentAsString());
        }
        assertThat(state.get("currentTurn").asText()).isEqualTo("BLACK");
    }
}
