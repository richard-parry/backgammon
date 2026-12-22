package com.backgammon.gnubg;

import com.backgammon.gnubg.GnuBgModels.GnuBgEval;
import com.backgammon.gnubg.GnuBgModels.PositionAnalysis;
import com.backgammon.gnubg.GnuBgModels.PositionClass;
import com.backgammon.model.MoveOption;
import com.backgammon.model.Player;
import com.backgammon.strategy.BoardSnapshot;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class GnuBgEngineTest {

    private static GnuBgEngine engine;

    @BeforeAll
    static void setUp() {
        engine = new GnuBgEngine();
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
    void loadsAllSixNetworksWithExactDimensions() {
        int[] summary = engine.getNetworkSummary();
        assertThat(summary).containsExactly(
                250, 128,   // nnContact
                214, 128,   // nnRace
                250, 128,   // nnCrashed
                200, 16,    // nnpContact
                200, 16,    // nnpCrashed
                200, 8      // nnpRace
        );
    }

    @Test
    void evaluatesStartingPositionCloseToEven() {
        BoardSnapshot start = initialBoard();
        GnuBgEval eval = engine.evaluatePosition(start, Player.WHITE);

        assertThat(eval.positionClass()).isEqualTo(PositionClass.CONTACT);
        assertThat(eval.winProb()).isBetween(0.45, 0.56);
        assertThat(eval.equity()).isBetween(-0.12, 0.16);
        assertThat(eval.winGammonProb()).isBetween(0.05, 0.25);
        assertThat(eval.loseGammonProb()).isBetween(0.05, 0.25);
    }

    @Test
    void ranksClassicOpeningThreeOneAsBestMove() {
        BoardSnapshot start = initialBoard();
        // White opening 3-1: best move is famously 8/5 6/5 (making the 5-point!)
        List<MoveOption> played = List.of(
                new MoveOption(7, 4, 3),
                new MoveOption(5, 4, 1)
        );
        PositionAnalysis analysis = engine.analyzeTurn(start, Player.WHITE, List.of(3, 1), played, 0);

        assertThat(analysis.bestMove()).isNotNull();
        assertThat(analysis.bestMove().notation()).isEqualTo("8/5 6/5");
        assertThat(analysis.equityLoss()).isCloseTo(0.0, within(1e-6));
    }

    @Test
    void ranksClassicOpeningSixOneAsBestMove() {
        BoardSnapshot start = initialBoard();
        // White opening 6-1: best move is famously 13/7 8/7 (making the bar point!)
        List<MoveOption> played = List.of(
                new MoveOption(12, 6, 6),
                new MoveOption(7, 6, 1)
        );
        PositionAnalysis analysis = engine.analyzeTurn(start, Player.WHITE, List.of(6, 1), played, 0);

        assertThat(analysis.bestMove()).isNotNull();
        assertThat(analysis.bestMove().notation()).isEqualTo("13/7 8/7");
        assertThat(analysis.equityLoss()).isCloseTo(0.0, within(1e-6));
    }

    @Test
    void evaluatesPureRaceAndFavorsBigLeader() {
        int[] points = new int[24];
        // White almost borne off in home board
        points[0] = 2;
        points[1] = 2;
        points[2] = 1;
        // Black far behind in race (still past midpoint)
        points[12] = -5;
        points[18] = -5;
        points[20] = -5;
        BoardSnapshot race = new BoardSnapshot(points, 0, 0, 10, 0);

        GnuBgEval eval = engine.evaluatePosition(race, Player.WHITE);
        assertThat(eval.positionClass()).isEqualTo(PositionClass.RACE);
        assertThat(eval.winProb()).isGreaterThan(0.95);
        assertThat(eval.equity()).isGreaterThan(0.90);
    }

    @Test
    void evaluatesCrashedAndOverPositionsCorrectly() {
        // Crashed: player has <= 6 checkers on board (and contact remains)
        int[] crashedPts = new int[24];
        crashedPts[0] = 2;
        crashedPts[1] = 2;
        crashedPts[23] = 1; // back checker in contact with opponent
        crashedPts[20] = -5;
        crashedPts[21] = -5;
        crashedPts[22] = -5;
        BoardSnapshot crashed = new BoardSnapshot(crashedPts, 0, 0, 10, 0);
        GnuBgEval crashedEval = engine.evaluatePosition(crashed, Player.WHITE);
        assertThat(crashedEval.positionClass()).isEqualTo(PositionClass.CRASHED);
        assertThat(crashedEval.winProb()).isBetween(0.0, 1.0);

        // Game Over: White won a backgammon (Black has 0 off and checker in White's home board)
        int[] overPts = new int[24];
        overPts[0] = -1; // Black checker in White's home board (indices 0..5)
        overPts[18] = -14;
        BoardSnapshot bgWin = new BoardSnapshot(overPts, 0, 0, 15, 0);
        GnuBgEval overEval = engine.evaluatePosition(bgWin, Player.WHITE);
        assertThat(overEval.positionClass()).isEqualTo(PositionClass.OVER);
        assertThat(overEval.winProb()).isEqualTo(1.0);
        assertThat(overEval.winGammonProb()).isEqualTo(1.0);
        assertThat(overEval.winBackgammonProb()).isEqualTo(1.0);
        assertThat(overEval.equity()).isCloseTo(3.0, within(1e-6));
    }
}
