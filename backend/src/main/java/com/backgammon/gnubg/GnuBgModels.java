package com.backgammon.gnubg;

import com.backgammon.model.MoveOption;
import com.backgammon.model.Player;
import com.backgammon.strategy.BoardSnapshot;

import java.util.List;

/**
 * Data models for the pure-Java GNU Backgammon neural network engine.
 */
public final class GnuBgModels {

    private GnuBgModels() {
    }

    public enum PositionClass {
        OVER,
        RACE,
        CRASHED,
        CONTACT
    }

    /**
     * Standard GNU Backgammon 5-output evaluation from the perspective of the player on roll.
     * Cubeless money-game equity is computed via Utility():
     * {@code win * 2 - 1 + (winGammon - loseGammon) + (winBackgammon - loseBackgammon)}.
     */
    public record GnuBgEval(
            double winProb,
            double winGammonProb,
            double winBackgammonProb,
            double loseGammonProb,
            double loseBackgammonProb,
            double equity,
            PositionClass positionClass
    ) {
        public double loseProb() {
            return Math.max(0.0, 1.0 - winProb);
        }

        /**
         * Inverts this evaluation from the opponent's perspective back to the mover's perspective.
         */
        public GnuBgEval invert() {
            return new GnuBgEval(
                    1.0 - winProb,
                    loseGammonProb,
                    loseBackgammonProb,
                    winGammonProb,
                    winBackgammonProb,
                    -equity,
                    positionClass
            );
        }
    }

    public record RankedMove(
            int rank,
            List<MoveOption> moves,
            String notation,
            BoardSnapshot resultingBoard,
            GnuBgEval eval
    ) {
    }

    public record PositionAnalysis(
            Player player,
            List<Integer> dice,
            int plies,
            PositionClass positionClass,
            List<RankedMove> candidates,
            RankedMove bestMove,
            RankedMove playedMove,
            double equityLoss
    ) {
    }
}
