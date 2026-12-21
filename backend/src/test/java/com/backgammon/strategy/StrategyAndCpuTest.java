package com.backgammon.strategy;

import com.backgammon.engine.BackgammonEngine;
import com.backgammon.model.CpuLevel;
import com.backgammon.model.GameMode;
import com.backgammon.model.GameState;
import com.backgammon.model.GameStatus;
import com.backgammon.model.MoveOption;
import com.backgammon.model.MoveRequest;
import com.backgammon.model.Player;
import com.backgammon.strategy.CpuPlayerService.CpuTurnPlan;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

class StrategyAndCpuTest {

    private StrategyLibrary strategyLibrary;
    private PositionEvaluator positionEvaluator;
    private CpuPlayerService cpuPlayerService;

    @BeforeEach
    void setUp() {
        strategyLibrary = new StrategyLibrary(new ObjectMapper());
        positionEvaluator = new PositionEvaluator(strategyLibrary);
        cpuPlayerService = new CpuPlayerService(strategyLibrary, positionEvaluator);
    }

    @Test
    void strategyLibraryLoadsAllOpeningsPlansAndLevels() {
        var catalog = strategyLibrary.getCatalog();
        assertThat(catalog.metadata().sources()).isNotEmpty();
        assertThat(catalog.openingBook()).hasSize(21); // 15 non-doubles + 6 doubles
        assertThat(catalog.openingBook()).containsKeys(
                "3-1", "6-1", "4-2", "5-3", "6-5", "6-4", "6-3", "6-2",
                "5-4", "5-2", "5-1", "4-3", "4-1", "3-2", "2-1",
                "6-6", "5-5", "4-4", "3-3", "2-2", "1-1"
        );
        assertThat(catalog.gamePlans()).containsKeys(
                "RUNNING", "PRIMING", "BLITZ", "HOLDING", "BACK_GAME"
        );
        assertThat(catalog.levels()).containsKeys(
                "BEGINNER", "INTERMEDIATE", "ADVANCED", "EXPERT"
        );
    }

    @Test
    void openingBookPlays31And61ForBlackAtAdvancedAndExpert() {
        for (CpuLevel level : List.of(CpuLevel.ADVANCED, CpuLevel.EXPERT)) {
            GameState state31 = createBlackStateWithRoll(3, 1);
            CpuTurnPlan plan31 = cpuPlayerService.planTurn(state31, level, new Random(42));
            assertThat(plan31.strategyLabel()).contains("Opening Book");
            assertThat(plan31.strategyLabel()).contains("3-1");
            // Canonical 8/5, 6/5 -> Black indices 16->19, 18->19
            assertThat(plan31.moves()).containsExactly(
                    new MoveOption(16, 19, 3),
                    new MoveOption(18, 19, 1)
            );

            GameState state61 = createBlackStateWithRoll(6, 1);
            CpuTurnPlan plan61 = cpuPlayerService.planTurn(state61, level, new Random(42));
            assertThat(plan61.strategyLabel()).contains("Opening Book");
            assertThat(plan61.strategyLabel()).contains("6-1");
            // Canonical 13/7, 8/7 -> Black indices 11->17, 16->17
            assertThat(plan61.moves()).containsExactly(
                    new MoveOption(11, 17, 6),
                    new MoveOption(16, 17, 1)
            );
        }
    }

    @Test
    void positionEvaluatorClassifiesRunningAndComputesKeithCount() {
        int[] points = new int[24];
        // White in home board (indices 0..5), Black in home board (indices 18..23): no contact
        points[0] = 3;  // White 1-pt: 3 checkers -> +4 Keith penalty
        points[1] = 2;  // White 2-pt: 2 checkers -> +1 Keith penalty
        points[2] = 4;  // White 3-pt: 4 checkers -> +1 Keith penalty
        points[3] = 2;  // White 4-pt: occupied (0 gap)
        points[4] = 0;  // White 5-pt: empty -> +1 Keith penalty
        points[5] = 4;  // White 6-pt: occupied (0 gap)

        points[18] = -5;
        points[19] = -5;
        points[20] = -5;

        BoardSnapshot board = new BoardSnapshot(points, 0, 0, 0, 0);

        assertThat(positionEvaluator.hasContact(board, Player.WHITE)).isFalse();
        assertThat(positionEvaluator.classifyGamePlan(board, Player.WHITE)).isEqualTo("RUNNING");

        int expectedRawPips = 3 * 1 + 2 * 2 + 4 * 3 + 2 * 4 + 4 * 6; // 3 + 4 + 12 + 8 + 24 = 51
        int expectedPenalty = 4 + 1 + 1 + 1; // 7
        assertThat(positionEvaluator.computePipCount(board, Player.WHITE)).isEqualTo(expectedRawPips);
        assertThat(positionEvaluator.computeKeithWastagePenalty(board, Player.WHITE)).isEqualTo(expectedPenalty);
        assertThat(positionEvaluator.computeKeithCount(board, Player.WHITE)).isEqualTo(expectedRawPips + expectedPenalty);
    }

    @Test
    void cpuHandlesBarReentryDoublesAndBearingOffAcrossAllLevels() {
        Random rng = new Random(123);

        for (CpuLevel level : CpuLevel.values()) {
            // Doubles from initial position
            GameState doublesState = createBlackStateWithRoll(4, 4);
            CpuTurnPlan doublesPlan = cpuPlayerService.planTurn(doublesState, level, rng);
            assertThat(doublesPlan.moves()).hasSize(4);
            verifyPlanLegalityAndInvariants(doublesState, doublesPlan.moves());

            // Bar re-entry position
            int[] barPoints = new int[24];
            barPoints[23] = 2;
            barPoints[12] = 5;
            barPoints[7] = 3;
            barPoints[5] = 5;
            barPoints[11] = -5;
            barPoints[16] = -3;
            barPoints[18] = -5;
            barPoints[0] = -1;
            GameState barState = new GameState(
                    "bar-test", barPoints, 0, 1, 0, 0,
                    Player.BLACK, GameStatus.WAITING_FOR_MOVE,
                    List.of(2, 5), List.of(2, 5),
                    List.of(new MoveOption(MoveRequest.BAR, 1, 2), new MoveOption(MoveRequest.BAR, 4, 5)),
                    null, "test", GameMode.ONE_PLAYER, level, null,
                    Player.BLACK, 1, 0, 0, 1, 1, null, null, false, false, null,
                    List.of(), false, false
            );
            CpuTurnPlan barPlan = cpuPlayerService.planTurn(barState, level, rng);
            assertThat(barPlan.moves()).isNotEmpty();
            assertThat(barPlan.moves().get(0).fromPoint()).isEqualTo(MoveRequest.BAR);
            verifyPlanLegalityAndInvariants(barState, barPlan.moves());

            // Bearing off position for Black (home board 18..23)
            int[] bearOffPoints = new int[24];
            bearOffPoints[0] = 5;
            bearOffPoints[1] = 5;
            bearOffPoints[2] = 5;
            bearOffPoints[20] = -2;
            bearOffPoints[22] = -3;
            GameState bearOffState = new GameState(
                    "bearoff-test", bearOffPoints, 0, 0, 0, 10,
                    Player.BLACK, GameStatus.WAITING_FOR_MOVE,
                    List.of(4, 2), List.of(4, 2),
                    new BoardSnapshot(bearOffPoints, 0, 0, 0, 10).computeLegalMoves(Player.BLACK, List.of(4, 2)),
                    null, "test", GameMode.ONE_PLAYER, level, null,
                    Player.BLACK, 1, 0, 0, 1, 1, null, null, false, false, null,
                    List.of(), false, false
            );
            CpuTurnPlan bearOffPlan = cpuPlayerService.planTurn(bearOffState, level, rng);
            assertThat(bearOffPlan.moves()).isNotEmpty();
            verifyPlanLegalityAndInvariants(bearOffState, bearOffPlan.moves());
        }
    }

    private GameState createBlackStateWithRoll(int d1, int d2) {
        BackgammonEngine engine = new BackgammonEngine("cpu-test", GameMode.ONE_PLAYER, CpuLevel.ADVANCED);
        // Complete a simple White turn first so it is Black's turn
        engine.rollDice(3, 1);
        engine.applyMove(new MoveRequest(7, 4));
        engine.applyMove(new MoveRequest(5, 4));
        // Now restore White's points so Black is on the initial formation facing a fresh board
        int[] initialPoints = new int[24];
        initialPoints[23] = 2;
        initialPoints[12] = 5;
        initialPoints[7] = 3;
        initialPoints[5] = 5;
        initialPoints[0] = -2;
        initialPoints[11] = -5;
        initialPoints[16] = -3;
        initialPoints[18] = -5;
        List<Integer> remaining = d1 == d2 ? List.of(d1, d1, d1, d1) : List.of(d1, d2);
        BoardSnapshot snap = new BoardSnapshot(initialPoints, 0, 0, 0, 0);
        return new GameState(
                "cpu-test",
                initialPoints,
                0, 0, 0, 0,
                Player.BLACK,
                GameStatus.WAITING_FOR_MOVE,
                List.of(d1, d2),
                remaining,
                snap.computeLegalMoves(Player.BLACK, remaining),
                null,
                "Black rolled",
                GameMode.ONE_PLAYER,
                CpuLevel.ADVANCED,
                null,
                Player.BLACK,
                1, 0, 0, 1, 1, null, null, false, false, null,
                List.of(), false, false
        );
    }

    @Test
    void cpuDoublingDecisionsFollowKeithCountInNonContactRaces() {
        // Strong lead for Black (1 checker on 1-pt = 1 pip) vs White (5 checkers on 6-pt = 30 pips)
        int[] strongLeadPoints = new int[24];
        strongLeadPoints[23] = -1; // Black 1-pt (canonical 1)
        strongLeadPoints[5] = 5;   // White 6-pt (canonical 6)
        GameState strongLeadState = new GameState(
                "dbl-strong", strongLeadPoints, 0, 0, 10, 14,
                Player.BLACK, GameStatus.WAITING_FOR_ROLL,
                List.of(), List.of(), List.of(),
                null, "test", GameMode.ONE_PLAYER, CpuLevel.ADVANCED, null,
                null, 5, 0, 0, 1, 1, null, null, false, true, null,
                List.of(), false, false
        );
        var offer = cpuPlayerService.decideOfferDouble(strongLeadState, CpuLevel.ADVANCED, new Random(1));
        assertThat(offer.acceptOrOffer()).isTrue();
        assertThat(offer.strategyLabel()).contains("Keith Count");

        // Hopeless race for Black when White offers a double -> Drop
        int[] hopelessPoints = new int[24];
        hopelessPoints[0] = 1;    // White 1-pt (1 pip)
        hopelessPoints[18] = -5;  // Black 6-pt (30 pips)
        GameState hopelessState = new GameState(
                "dbl-drop", hopelessPoints, 0, 0, 14, 10,
                Player.WHITE, GameStatus.WAITING_FOR_DOUBLE_RESPONSE,
                List.of(), List.of(), List.of(),
                null, "test", GameMode.ONE_PLAYER, CpuLevel.ADVANCED, null,
                null, 5, 0, 0, 1, 1, null, Player.WHITE, false, false, null,
                List.of(), false, false
        );
        var drop = cpuPlayerService.decideDoubleResponse(hopelessState, CpuLevel.ADVANCED, new Random(1));
        assertThat(drop.acceptOrOffer()).isFalse();
        assertThat(drop.strategyLabel()).contains("Drop");

        // Close race when White offers a double -> Take
        int[] closePoints = new int[24];
        closePoints[3] = 2;   // White 4-pt (8 pips)
        closePoints[2] = 2;   // White 3-pt (6 pips) -> total 14 pips
        closePoints[20] = -2; // Black 4-pt (8 pips)
        closePoints[21] = -2; // Black 3-pt (6 pips) -> total 14 pips
        GameState closeState = new GameState(
                "dbl-take", closePoints, 0, 0, 11, 11,
                Player.WHITE, GameStatus.WAITING_FOR_DOUBLE_RESPONSE,
                List.of(), List.of(), List.of(),
                null, "test", GameMode.ONE_PLAYER, CpuLevel.ADVANCED, null,
                null, 5, 0, 0, 1, 1, null, Player.WHITE, false, false, null,
                List.of(), false, false
        );
        var take = cpuPlayerService.decideDoubleResponse(closeState, CpuLevel.ADVANCED, new Random(1));
        assertThat(take.acceptOrOffer()).isTrue();
        assertThat(take.strategyLabel()).contains("Take");
    }

    private void verifyPlanLegalityAndInvariants(GameState initial, List<MoveOption> moves) {
        BoardSnapshot sim = BoardSnapshot.fromGameState(initial);
        List<Integer> remaining = new java.util.ArrayList<>(initial.remainingDice());

        for (MoveOption move : moves) {
            List<MoveOption> legal = sim.computeLegalMoves(initial.currentTurn(), remaining);
            assertThat(legal).contains(move);
            sim.applyMove(initial.currentTurn(), move);
            remaining.remove(Integer.valueOf(move.dieUsed()));
        }

        int whiteTotal = sim.getBarCount(Player.WHITE) + sim.getBorneOff(Player.WHITE);
        int blackTotal = sim.getBarCount(Player.BLACK) + sim.getBorneOff(Player.BLACK);
        for (int p : sim.getPoints()) {
            if (p > 0) whiteTotal += p;
            if (p < 0) blackTotal += -p;
        }
        assertThat(whiteTotal).isEqualTo(15);
        assertThat(blackTotal).isEqualTo(15);
    }
}
