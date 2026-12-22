package com.backgammon.analysis;

import com.backgammon.analysis.AnalysisModels.BlunderLevel;
import com.backgammon.analysis.AnalysisModels.MoveAnalysisResponse;
import com.backgammon.gnubg.GnuBgEngine;
import com.backgammon.model.GameMode;
import com.backgammon.model.GameState;
import com.backgammon.model.GameStatus;
import com.backgammon.model.MoveOption;
import com.backgammon.model.Player;
import com.backgammon.model.CpuLevel;
import com.backgammon.strategy.BoardSnapshot;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MoveAnalysisServiceTest {

    private static MoveAnalysisService service;

    @BeforeAll
    static void setUp() {
        GnuBgEngine engine = new GnuBgEngine();
        ExplanationService explainer = new ExplanationService();
        service = new MoveAnalysisService(engine, explainer);
    }

    private static BoardSnapshot initialBoard() {
        int[] points = new int[24];
        points[23] = 2;
        points[12] = 5;
        points[7] = 3;
        points[5] = 5;
        points[0] = -2;
        points[11] = -5;
        points[16] = -3;
        points[18] = -5;
        return new BoardSnapshot(points, 0, 0, 0, 0);
    }

    @Test
    void detectsBlunderOnBadOpeningThreeOneAndProducesGroundedExplanation() {
        BoardSnapshot start = initialBoard();
        // Terrible 3-1 play: 24/23 24/21 (splits both back checkers into easy direct shots!)
        List<MoveOption> blunderMoves = List.of(
                new MoveOption(23, 22, 1),
                new MoveOption(23, 20, 3)
        );

        MoveAnalysisResponse res = service.analyzeTurn(
                "test-game", 1, 1, start, Player.WHITE, List.of(3, 1), blunderMoves, 0.08, 0, true
        );

        assertThat(res.bestMove().notation()).isEqualTo("8/5 6/5");
        assertThat(res.playedMove().notation()).contains("24/");
        assertThat(res.equityLoss()).isGreaterThanOrEqualTo(0.08);
        assertThat(res.isMistake()).isTrue();
        assertThat(res.blunderLevel()).isIn(BlunderLevel.BLUNDER, BlunderLevel.HUGE_BLUNDER);
        assertThat(res.isBlunder()).isTrue();
        assertThat(res.isBestMove()).isFalse();
        assertThat(res.features().notableDeltas()).isNotEmpty();

        assertThat(res.explanation()).isNotNull();
        assertThat(res.explanation().summary()).isNotBlank().doesNotContain("8/5 6/5");
        assertThat(res.explanation().simple().race()).isNotBlank().doesNotContain("8/5 6/5");
        assertThat(res.explanation().simple().board()).isNotBlank().doesNotContain("8/5 6/5");
        assertThat(res.explanation().simple().threat()).isNotBlank().doesNotContain("8/5 6/5");
        assertThat(res.explanation().reasons()).isNotEmpty();
        assertThat(res.explanation().reasons()).allSatisfy(r -> assertThat(r).doesNotContain("8/5 6/5"));
        assertThat(res.explanation().coachTip()).isNotBlank().doesNotContain("8/5 6/5");
        assertThat(res.explanation().bestMoveHint())
                .isNotBlank()
                .contains("point 5")
                .doesNotContain("8/5 6/5");
        assertThat(res.explanation().provider()).isEqualTo("gnubg-coach");
    }

    @Test
    void recognizesBestOpeningMoveWithZeroLoss() {
        BoardSnapshot start = initialBoard();
        List<MoveOption> bestMoves = List.of(
                new MoveOption(7, 4, 3),
                new MoveOption(5, 4, 1)
        );

        MoveAnalysisResponse res = service.analyzeTurn(
                "test-game", 1, 1, start, Player.WHITE, List.of(3, 1), bestMoves, 0.08, 0, true
        );

        assertThat(res.isBestMove()).isTrue();
        assertThat(res.isMistake()).isFalse();
        assertThat(res.isBlunder()).isFalse();
        assertThat(res.blunderLevel()).isEqualTo(BlunderLevel.NONE);
        assertThat(res.equityLoss()).isLessThan(1e-4);
        assertThat(res.explanation()).isNotNull();
        assertThat(res.explanation().summary()).contains("8/5 6/5");
        assertThat(res.explanation().bestMoveHint()).isEmpty();
    }

    @Test
    void suggestsBestOpeningThreeOneMoveWithGroundedReasons() {
        BoardSnapshot start = initialBoard();
        var suggestion = service.suggestMove(
                "test-game", 1, start, Player.WHITE, List.of(3, 1), List.of(3, 1), 0
        );

        assertThat(suggestion.bestMove().notation()).isEqualTo("8/5 6/5");
        assertThat(suggestion.topMoves()).isNotEmpty();
        assertThat(suggestion.topMoves().size()).isLessThanOrEqualTo(3);
        assertThat(suggestion.forcedMove()).isFalse();
        assertThat(suggestion.summary()).contains("8/5 6/5");
        assertThat(suggestion.reasons())
                .isNotEmpty()
                .anySatisfy(r -> assertThat(r.toLowerCase()).contains("home board"));
        assertThat(suggestion.hints())
                .isNotEmpty()
                .anySatisfy(h -> assertThat(h.toLowerCase()).contains("home board"))
                .allSatisfy(h -> assertThat(h).doesNotContain("8/5 6/5").doesNotContain("/"));
    }

    @Test
    void suggestsTakeAndPassOnDoubleOffersWithNonSpoilerHints() {
        // 1. Even/close race double offer (Black doubles White) -> Take
        int[] closePoints = new int[24];
        closePoints[3] = 2;   // White 4-pt (8 pips)
        closePoints[2] = 2;   // White 3-pt (6 pips) -> total 14 pips
        closePoints[20] = -2; // Black 4-pt (8 pips)
        closePoints[21] = -2; // Black 3-pt (6 pips) -> total 14 pips
        BoardSnapshot closeBoard = new BoardSnapshot(closePoints, 0, 0, 11, 11);
        GameState closeState = new GameState(
                "dbl-take-hint", closePoints, 0, 0, 11, 11,
                Player.BLACK, GameStatus.WAITING_FOR_DOUBLE_RESPONSE,
                List.of(), List.of(), List.of(),
                null, "test", GameMode.TWO_PLAYER, CpuLevel.ADVANCED, null,
                null, 5, 0, 0, 1, 1, null, Player.BLACK, false, false, null,
                List.of(), false, false, true, false, List.of(), List.of()
        );
        var takeHint = service.suggestDoubleResponse("dbl-take-hint", closeState, closeBoard);
        assertThat(takeHint.recommendedTake()).isTrue();
        assertThat(takeHint.takeEquity()).isGreaterThanOrEqualTo(takeHint.passEquity());
        assertThat(takeHint.hints())
                .isNotEmpty()
                .allSatisfy(h -> assertThat(h.toLowerCase())
                        .doesNotContain("recommended decision")
                        .doesNotContain("you should take")
                        .doesNotContain("you should pass"));
        assertThat(takeHint.reasons()).isNotEmpty();

        // 2. Hopeless race double offer (Black 1 checker on Black 1-pt vs White 5 checkers on White 6-pt) -> Pass
        int[] hopelessPoints = new int[24];
        hopelessPoints[23] = -1; // Black 1-pt (1 pip)
        hopelessPoints[5] = 5;   // White 6-pt (30 pips)
        BoardSnapshot hopelessBoard = new BoardSnapshot(hopelessPoints, 0, 0, 10, 14);
        GameState hopelessState = new GameState(
                "dbl-pass-hint", hopelessPoints, 0, 0, 10, 14,
                Player.BLACK, GameStatus.WAITING_FOR_DOUBLE_RESPONSE,
                List.of(), List.of(), List.of(),
                null, "test", GameMode.TWO_PLAYER, CpuLevel.ADVANCED, null,
                null, 5, 0, 0, 1, 1, null, Player.BLACK, false, false, null,
                List.of(), false, false, true, false, List.of(), List.of()
        );
        var passHint = service.suggestDoubleResponse("dbl-pass-hint", hopelessState, hopelessBoard);
        assertThat(passHint.recommendedTake()).isFalse();
        assertThat(passHint.takeEquity()).isLessThan(passHint.passEquity());
        assertThat(passHint.hints()).isNotEmpty();
        assertThat(passHint.reasons()).isNotEmpty();
    }
}
