package com.backgammon.controller;

import com.backgammon.analysis.AnalysisModels.AnalyzeTurnRequest;
import com.backgammon.analysis.AnalysisModels.DoubleSuggestionResponse;
import com.backgammon.analysis.AnalysisModels.ExplanationResult;
import com.backgammon.analysis.AnalysisModels.MoveAnalysisResponse;
import com.backgammon.analysis.AnalysisModels.MoveSuggestionResponse;
import com.backgammon.analysis.MatchStudyModels.GeminiStatusResponse;
import com.backgammon.analysis.MatchStudyModels.MatchStudyReportResponse;
import com.backgammon.analysis.MatchStudyModels.StudyFollowUpRequest;
import com.backgammon.analysis.MatchStudyModels.StudyFollowUpResponse;
import com.backgammon.analysis.MatchStudyModels.StudyReportRequest;
import com.backgammon.model.CreateGameRequest;
import com.backgammon.model.DoubleResponseRequest;
import com.backgammon.model.GameSettingsRequest;
import com.backgammon.model.GameState;
import com.backgammon.model.MoveBatchRequest;
import com.backgammon.model.MoveRequest;
import com.backgammon.model.ResignRequest;
import com.backgammon.service.GameService;
import com.backgammon.service.GameService.MatExport;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/games")
public class GameController {

    private final GameService gameService;

    public GameController(GameService gameService) {
        this.gameService = gameService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GameState createGame(@RequestBody(required = false) CreateGameRequest request) {
        return gameService.createGame(request);
    }

    @GetMapping("/{id}")
    public GameState getGame(@PathVariable String id) {
        return gameService.getGame(id);
    }

    @PutMapping("/{id}/settings")
    public GameState updateSettings(@PathVariable String id, @RequestBody GameSettingsRequest request) {
        return gameService.updateSettings(id, request);
    }

    @PostMapping("/{id}/roll")
    public GameState rollDice(@PathVariable String id) {
        return gameService.rollDice(id);
    }

    @PostMapping("/{id}/move")
    public GameState makeMove(@PathVariable String id, @RequestBody MoveRequest move) {
        return gameService.makeMove(id, move);
    }

    @PostMapping("/{id}/move-batch")
    public GameState makeMoveBatch(@PathVariable String id, @RequestBody MoveBatchRequest request) {
        return gameService.makeMoveBatch(id, request);
    }

    @PostMapping("/{id}/undo")
    public GameState undoMove(@PathVariable String id) {
        return gameService.undoMove(id);
    }

    @PostMapping("/{id}/confirm")
    public GameState confirmTurn(@PathVariable String id) {
        return gameService.confirmTurn(id);
    }

    @PostMapping("/{id}/redo-turn")
    public GameState redoLastTurn(@PathVariable String id) {
        return gameService.redoLastTurn(id);
    }

    @PostMapping("/{id}/double")
    public GameState offerDouble(@PathVariable String id) {
        return gameService.offerDouble(id);
    }

    @PostMapping("/{id}/double/respond")
    public GameState respondToDouble(@PathVariable String id, @RequestBody DoubleResponseRequest request) {
        return gameService.respondToDouble(id, request);
    }

    @PostMapping("/{id}/next-game")
    public GameState startNextGame(@PathVariable String id) {
        return gameService.startNextGame(id);
    }

    @PostMapping("/{id}/cpu-step")
    public GameState executeCpuStep(@PathVariable String id) {
        return gameService.executeCpuStep(id);
    }

    @PostMapping("/{id}/cpu-turn")
    public GameState executeCpuTurn(@PathVariable String id) {
        return gameService.executeCpuTurn(id);
    }

    @PostMapping("/{id}/reset")
    public GameState resetGame(@PathVariable String id) {
        return gameService.resetGame(id);
    }

    @PostMapping("/{id}/resign")
    public GameState resignGame(@PathVariable String id, @RequestBody ResignRequest request) {
        return gameService.resign(id, request);
    }

    @GetMapping(value = "/{id}/export/mat", produces = "text/plain;charset=UTF-8")
    public ResponseEntity<String> exportMatchMat(@PathVariable String id) {
        MatExport export = gameService.exportMatchMat(id);
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "plain", java.nio.charset.StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + export.filename() + "\"")
                .body(export.content());
    }

    @PostMapping("/{id}/analyze")
    public MoveAnalysisResponse analyzeLastTurn(
            @PathVariable String id,
            @RequestBody(required = false) AnalyzeTurnRequest request
    ) {
        return gameService.analyzeLastTurn(id, request);
    }

    @GetMapping("/{id}/analysis/latest")
    public ResponseEntity<MoveAnalysisResponse> getLatestAnalysis(@PathVariable String id) {
        return gameService.getLatestAnalysis(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/{id}/explain")
    public ExplanationResult explainLastTurn(
            @PathVariable String id,
            @RequestBody(required = false) AnalyzeTurnRequest request
    ) {
        return gameService.explainLastTurn(id, request);
    }

    @PostMapping("/{id}/suggest")
    public MoveSuggestionResponse suggestMove(
            @PathVariable String id,
            @RequestBody(required = false) AnalyzeTurnRequest request
    ) {
        return gameService.suggestMove(id, request);
    }

    @PostMapping("/{id}/suggest-double")
    public DoubleSuggestionResponse suggestDoubleResponse(@PathVariable String id) {
        return gameService.suggestDoubleResponse(id);
    }

    @GetMapping("/gemini/status")
    public GeminiStatusResponse getGeminiStatus() {
        return gameService.getGeminiStatus();
    }

    @PostMapping("/{id}/study-report")
    public MatchStudyReportResponse generateStudyReport(
            @PathVariable String id,
            @RequestBody(required = false) StudyReportRequest request
    ) {
        return gameService.generateStudyReport(id, request);
    }

    @PostMapping("/{id}/study-report/ask")
    public StudyFollowUpResponse askStudyReportFollowUp(
            @PathVariable String id,
            @RequestBody StudyFollowUpRequest request
    ) {
        return gameService.askStudyReportFollowUp(id, request);
    }
}
