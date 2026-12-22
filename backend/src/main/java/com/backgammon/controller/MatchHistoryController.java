package com.backgammon.controller;

import com.backgammon.model.GameStatus;
import com.backgammon.persistence.dto.PersistenceModels.GameRecordDto;
import com.backgammon.persistence.dto.PersistenceModels.MatchDetailDto;
import com.backgammon.persistence.dto.PersistenceModels.MatchSummaryDto;
import com.backgammon.persistence.dto.PersistenceModels.UserResultsSummaryDto;
import com.backgammon.persistence.service.GamePersistenceService;
import com.backgammon.security.AuthenticatedUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api")
public class MatchHistoryController {

    private final GamePersistenceService gamePersistenceService;

    public MatchHistoryController(GamePersistenceService gamePersistenceService) {
        this.gamePersistenceService = gamePersistenceService;
    }

    @GetMapping("/matches")
    public List<MatchSummaryDto> listMatches(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(required = false) Integer matchLength,
            @RequestParam(required = false) GameStatus status
    ) {
        return gamePersistenceService.listMatches(user, matchLength, status);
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

    @GetMapping("/results")
    public UserResultsSummaryDto getUserResults(
            @AuthenticationPrincipal AuthenticatedUser user
    ) {
        return gamePersistenceService.getUserResults(user);
    }
}
