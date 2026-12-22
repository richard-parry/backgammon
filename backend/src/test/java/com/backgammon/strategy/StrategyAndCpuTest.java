package com.backgammon.strategy;

import com.backgammon.engine.BackgammonEngine;
import com.backgammon.gnubg.GnuBgEngine;
import com.backgammon.model.CpuLevel;
import com.backgammon.model.GameMode;
import com.backgammon.model.GameState;
import com.backgammon.model.GameStatus;
import com.backgammon.model.MoveOption;
import com.backgammon.model.MoveRequest;
import com.backgammon.model.Player;
import com.backgammon.strategy.CpuPlayerService.CpuTurnPlan;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

class StrategyAndCpuTest {

    private static final GnuBgEngine GNU_BG_ENGINE = new GnuBgEngine();

    private CpuPlayerService cpuPlayerService;

    @BeforeEach
    void setUp() {
        cpuPlayerService = new CpuPlayerService(GNU_BG_ENGINE);
    }

    @Test
    void gnuBgPlaysStandardOpeningRolls31And61ForBlackAtAdvancedAndExpert() {
        for (CpuLevel level : List.of(CpuLevel.ADVANCED, CpuLevel.EXPERT)) {
            GameState state31 = createBlackStateWithRoll(3, 1);
            CpuTurnPlan plan31 = cpuPlayerService.planTurn(state31, level, new Random(42));
            assertThat(plan31.strategyLabel()).contains("GNU Backgammon");
            assertThat(plan31.strategyLabel()).doesNotContain("Opening Book");
            // Canonical 8/5, 6/5 -> Black indices 16->19, 18->19
            assertThat(plan31.moves()).containsExactlyInAnyOrder(
                    new MoveOption(16, 19, 3),
                    new MoveOption(18, 19, 1)
            );

            GameState state61 = createBlackStateWithRoll(6, 1);
            CpuTurnPlan plan61 = cpuPlayerService.planTurn(state61, level, new Random(42));
            assertThat(plan61.strategyLabel()).contains("GNU Backgammon");
            assertThat(plan61.strategyLabel()).doesNotContain("Opening Book");
            // Canonical 13/7, 8/7 -> Black indices 11->17, 16->17
            assertThat(plan61.moves()).containsExactlyInAnyOrder(
                    new MoveOption(11, 17, 6),
                    new MoveOption(16, 17, 1)
            );
        }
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
                    List.of(), false, false, true, false, List.of(), List.of()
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
                    List.of(), false, false, true, false, List.of(), List.of()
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
                List.of(), false, false, true, false, List.of(), List.of()
        );
    }

    @Test
    void cpuDoublingDecisionsUseGnuBgInNonContactRaces() {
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
                List.of(), false, false, true, false, List.of(), List.of()
        );
        var offer = cpuPlayerService.decideOfferDouble(strongLeadState, CpuLevel.ADVANCED, new Random(1));
        assertThat(offer.acceptOrOffer()).isTrue();
        assertThat(offer.strategyLabel()).contains("GNU Backgammon Double");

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
                List.of(), false, false, true, false, List.of(), List.of()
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
                List.of(), false, false, true, false, List.of(), List.of()
        );
        var take = cpuPlayerService.decideDoubleResponse(closeState, CpuLevel.ADVANCED, new Random(1));
        assertThat(take.acceptOrOffer()).isTrue();
        assertThat(take.strategyLabel()).contains("Take");
    }

    @Test
    void cpuRejectsResignationWhenMoreThanTenPercentChanceOfMorePoints() {
        // 1. CPU (Black) has borne off 10 checkers; White has 0 borne off and all 15 far back -> huge gammon chance
        int[] gammonPoints = new int[24];
        gammonPoints[12] = 15; // White still in outfield
        gammonPoints[22] = -5; // Black ready to bear off
        GameState gammonState = new GameState(
                "resign-gammon", gammonPoints, 0, 0, 0, 10,
                Player.WHITE, GameStatus.WAITING_FOR_ROLL,
                List.of(), List.of(), List.of(),
                null, "test", GameMode.ONE_PLAYER, CpuLevel.ADVANCED, null,
                null, 7, 0, 0, 1, 1, null, null, false, false, null,
                List.of(), false, false, true, false, List.of(), List.of()
        );
        var rejectSingle = cpuPlayerService.decideResignResponse(gammonState, 1);
        assertThat(rejectSingle.accept()).isFalse();
        assertThat(rejectSingle.morePointsProbability()).isGreaterThan(CpuPlayerService.RESIGN_REJECT_THRESHOLD);
        assertThat(rejectSingle.reason()).contains("CPU rejected resignation");

        // Always accept match-ending resignation (offeredPoints == pointsToMatch)
        var acceptMatch = cpuPlayerService.decideResignResponse(gammonState, 7);
        assertThat(acceptMatch.accept()).isTrue();

        // 2. White has already borne off 1 checker -> 0% gammon chance -> CPU accepts Single (1 pt)
        int[] savedGammonPoints = new int[24];
        savedGammonPoints[5] = 14;
        savedGammonPoints[22] = -5;
        GameState savedGammonState = new GameState(
                "resign-saved", savedGammonPoints, 0, 0, 1, 10,
                Player.WHITE, GameStatus.WAITING_FOR_ROLL,
                List.of(), List.of(), List.of(),
                null, "test", GameMode.ONE_PLAYER, CpuLevel.ADVANCED, null,
                null, 7, 0, 0, 1, 1, null, null, false, false, null,
                List.of(), false, false, true, false, List.of(), List.of()
        );
        var acceptSingle = cpuPlayerService.decideResignResponse(savedGammonState, 1);
        assertThat(acceptSingle.accept()).isTrue();

        // 3. CPU has borne off 12 checkers while White has 2 checkers trapped on Black's 1-point -> high backgammon chance
        int[] bgPoints = new int[24];
        bgPoints[23] = 2;   // White trapped on Black's 1-point (canonical 24)
        bgPoints[5] = 13;   // Rest of White's checkers
        bgPoints[22] = -3;  // Black only needs 3 checkers off
        GameState bgState = new GameState(
                "resign-bg", bgPoints, 0, 0, 0, 12,
                Player.WHITE, GameStatus.WAITING_FOR_ROLL,
                List.of(), List.of(), List.of(),
                null, "test", GameMode.ONE_PLAYER, CpuLevel.ADVANCED, null,
                null, 7, 0, 0, 1, 1, null, null, false, false, null,
                List.of(), false, false, true, false, List.of(), List.of()
        );
        var rejectGammon = cpuPlayerService.decideResignResponse(bgState, 2);
        assertThat(rejectGammon.accept()).isFalse();
        assertThat(rejectGammon.morePointsProbability()).isGreaterThan(CpuPlayerService.RESIGN_REJECT_THRESHOLD);
        assertThat(rejectGammon.reason()).contains("backgammon");

        // Offering full backgammon (3 pts) is accepted
        var acceptBackgammon = cpuPlayerService.decideResignResponse(bgState, 3);
        assertThat(acceptBackgammon.accept()).isTrue();
    }

    @Test
    void cpuAutoResignsHopelessNoContactRaceAndDoesNotResignWithContact() {
        // Hopeless no-contact race: White has 1 checker on 1-point, Black has 14 checkers stuck far away (1 borne off)
        int[] hopelessRace = new int[24];
        hopelessRace[0] = 1;
        hopelessRace[18] = -14;
        GameState hopelessState = new GameState(
                "cpu-resign-yes", hopelessRace, 0, 0, 14, 1,
                Player.BLACK, GameStatus.WAITING_FOR_ROLL,
                List.of(), List.of(), List.of(),
                null, "test", GameMode.ONE_PLAYER, CpuLevel.EXPERT, null,
                null, 5, 0, 0, 1, 1, null, null, false, false, null,
                List.of(), false, false, true, false, List.of(), List.of()
        );
        assertThat(cpuPlayerService.decideCpuResign(hopelessState)).contains(1);

        // Contact remains -> CPU never auto-resigns
        int[] contactPoints = new int[24];
        contactPoints[23] = 1; // White checker behind Black's home board -> contact
        contactPoints[18] = -14;
        GameState contactState = new GameState(
                "cpu-resign-no", contactPoints, 0, 0, 14, 1,
                Player.BLACK, GameStatus.WAITING_FOR_ROLL,
                List.of(), List.of(), List.of(),
                null, "test", GameMode.ONE_PLAYER, CpuLevel.EXPERT, null,
                null, 5, 0, 0, 1, 1, null, null, false, false, null,
                List.of(), false, false, true, false, List.of(), List.of()
        );
        assertThat(cpuPlayerService.decideCpuResign(contactState)).isEmpty();
    }

    @Test
    void cpuDoesNotOfferDoubleWhenExistingCubeAlreadyWinsMatch() {
        int[] dominantPoints = new int[24];
        dominantPoints[23] = -1;
        dominantPoints[5] = 5;
        GameState matchPointCube = new GameState(
                "dbl-cap", dominantPoints, 0, 0, 10, 14,
                Player.BLACK, GameStatus.WAITING_FOR_ROLL,
                List.of(), List.of(), List.of(),
                null, "test", GameMode.ONE_PLAYER, CpuLevel.EXPERT, null,
                null, 5, 0, 3, 2, 2, null, null, false, false, null,
                List.of(), false, false, true, false, List.of(), List.of()
        );
        var offer = cpuPlayerService.decideOfferDouble(matchPointCube, CpuLevel.EXPERT, new Random(1));
        assertThat(offer.acceptOrOffer()).isFalse();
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
