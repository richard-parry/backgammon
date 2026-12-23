package com.backgammon.controller;

import com.backgammon.analysis.FullMatchAnalysisService;
import com.backgammon.analysis.MatchAnalysisModels.AnalyzedMoveEntry;
import com.backgammon.analysis.MatchAnalysisModels.FullMatchAnalysisResponse;
import com.backgammon.model.GameStatus;
import com.backgammon.persistence.dto.PersistenceModels.GameRecordDto;
import com.backgammon.persistence.dto.PersistenceModels.MatchDetailDto;
import com.backgammon.persistence.dto.PersistenceModels.MatchHistoryPageDto;
import com.backgammon.persistence.dto.PersistenceModels.MatchSummaryDto;
import com.backgammon.persistence.dto.PersistenceModels.UserResultsSummaryDto;
import com.backgammon.persistence.service.GamePersistenceService;
import com.backgammon.persistence.service.GamePersistenceService.MatchMatExport;
import com.backgammon.security.AuthenticatedUser;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class MatchHistoryController {

    private final GamePersistenceService gamePersistenceService;
    private final FullMatchAnalysisService fullMatchAnalysisService;

    public MatchHistoryController(
            GamePersistenceService gamePersistenceService,
            FullMatchAnalysisService fullMatchAnalysisService
    ) {
        this.gamePersistenceService = gamePersistenceService;
        this.fullMatchAnalysisService = fullMatchAnalysisService;
    }

    @GetMapping("/matches")
    public List<MatchSummaryDto> listMatches(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(required = false) Integer matchLength,
            @RequestParam(required = false) GameStatus status,
            @RequestParam(required = false) Boolean starred,
            @RequestParam(defaultValue = "false") boolean hasMoves
    ) {
        return gamePersistenceService.listMatches(user, matchLength, status, starred, hasMoves);
    }

    @GetMapping("/matches/page")
    public MatchHistoryPageDto listMatchesPage(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(required = false) Integer matchLength,
            @RequestParam(required = false) GameStatus status,
            @RequestParam(required = false) Boolean starred,
            @RequestParam(required = false) String source,
            @RequestParam(defaultValue = "true") boolean hasMoves,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return gamePersistenceService.listMatchesPage(user, matchLength, status, starred, source, hasMoves, page, size);
    }

    @GetMapping("/matches/{matchId}")
    public MatchDetailDto getMatchDetail(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable String matchId
    ) {
        return gamePersistenceService.getMatchDetail(user, matchId);
    }

    @GetMapping("/matches/{matchId}/games")
    public List<GameRecordDto> getMatchGames(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable String matchId
    ) {
        return gamePersistenceService.getMatchGames(user, matchId);
    }

    @PatchMapping("/matches/{matchId}/star")
    public MatchSummaryDto toggleMatchStar(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable String matchId,
            @RequestBody(required = false) Map<String, Boolean> body
    ) {
        Boolean starred = body != null ? body.get("starred") : null;
        return gamePersistenceService.setMatchStarred(user, matchId, starred);
    }

    @GetMapping("/matches/{matchId}/export/mat")
    public ResponseEntity<String> exportMatchMat(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable String matchId
    ) {
        MatchMatExport export = gamePersistenceService.getMatchMatExport(user, matchId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + export.filename() + "\"")
                .contentType(MediaType.parseMediaType("text/plain; charset=utf-8"))
                .body(export.content());
    }

    @GetMapping("/matches/{matchId}/analysis")
    public FullMatchAnalysisResponse getMatchAnalysis(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable String matchId,
            @RequestParam(defaultValue = "0") int plies
    ) {
        return fullMatchAnalysisService.analyzeMatch(user, matchId, plies);
    }

    @GetMapping("/matches/{matchId}/analysis/turn")
    public AnalyzedMoveEntry getMatchTurnAnalysis(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable String matchId,
            @RequestParam int gameNumber,
            @RequestParam int eventIndex,
            @RequestParam(defaultValue = "1") int plies,
            @RequestParam(defaultValue = "true") boolean includeExplanation
    ) {
        return fullMatchAnalysisService.analyzeSingleTurn(
                user, matchId, gameNumber, eventIndex, plies, includeExplanation
        );
    }

    @GetMapping("/results")
    public UserResultsSummaryDto getUserResults(
            @AuthenticationPrincipal AuthenticatedUser user
    ) {
        return gamePersistenceService.getUserResults(user);
    }
}
