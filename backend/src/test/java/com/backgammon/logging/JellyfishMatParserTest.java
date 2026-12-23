package com.backgammon.logging;

import com.backgammon.engine.BackgammonEngine;
import com.backgammon.logging.JellyfishMatParser.ParsedMatMatch;
import com.backgammon.model.CpuLevel;
import com.backgammon.model.GameMode;
import com.backgammon.model.MoveRequest;
import com.backgammon.model.Player;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class JellyfishMatParserTest {

    @Test
    void roundTripsBackgammonEngineMatchThroughMatFormatAndParser() {
        BackgammonEngine engine = new BackgammonEngine("mat-roundtrip-1234", GameMode.ONE_PLAYER, CpuLevel.EXPERT, 3);

        // Turn 1: White rolls 3-1 and makes the 5-point
        engine.rollDice(3, 1);
        engine.applyMove(new MoveRequest(7, 4));
        engine.applyMove(new MoveRequest(5, 4));
        engine.confirmTurn();

        // Turn 2: Black rolls 6-4 and moves
        engine.rollDice(6, 4);
        engine.applyMove(new MoveRequest(0, 6));
        engine.applyMove(new MoveRequest(6, 10));
        engine.confirmTurn();

        // Double + Drop ends Game 1 (White leads 1-0)
        engine.offerDouble();
        engine.respondToDouble(false);

        String mat = JellyfishMatFormatter.format(engine);
        Instant fallback = engine.getMatchStartedAt();

        ParsedMatMatch parsed = JellyfishMatParser.parse(mat, "fallback", fallback);

        assertThat(parsed.matchId()).isEqualTo("mat-roundtrip-1234");
        assertThat(parsed.matchLength()).isEqualTo(3);
        assertThat(parsed.gameMode()).isEqualTo(GameMode.ONE_PLAYER);
        assertThat(parsed.cpuLevel()).isEqualTo(CpuLevel.EXPERT);
        assertThat(parsed.opponentName()).isEqualTo("CPU_Expert");
        assertThat(parsed.whiteScore()).isEqualTo(1);
        assertThat(parsed.blackScore()).isEqualTo(0);
        assertThat(parsed.matchFinished()).isFalse();
        assertThat(parsed.completedTurns()).hasSize(2);
        assertThat(parsed.completedTurns().get(0).player()).isEqualTo(Player.WHITE);
        assertThat(parsed.completedTurns().get(0).dice()).containsExactly(3, 1);
        assertThat(parsed.completedTurns().get(0).startBoard().matches(JellyfishMatParser.initialBoard())).isTrue();
        assertThat(parsed.completedTurns().get(1).player()).isEqualTo(Player.BLACK);
        assertThat(parsed.completedTurns().get(1).dice()).containsExactly(6, 4);
        assertThat(parsed.completedTurns().get(1).startBoard().matches(parsed.completedTurns().get(0).endBoard())).isTrue();
    }

    @Test
    void parsesDanceRollsAndWinsAndTheMatch() {
        String mat = """
                ; [Site "Backgammon"]
                ; [Match ID "dance-test-0001"]
                ; [Player 1 "White"]
                ; [Player 2 "Black"]
                ; [EventDate "2026.12.22"]
                ; [EventTime "03.15"]
                ; [Variation "Backgammon"]
                ; [Unrated "Off"]
                ; [Crawford "On"]
                ; [CubeLimit "64"]

                3 point match

                 Game 1
                 White : 0                       Black : 0
                  1) 64: 8/2 6/2                 21: 6/5 13/11
                  2) 66:                         41: 8/4 4/3
                  3)  Doubles => 2                Drops
                      Wins 3 points and the match
                """;

        ParsedMatMatch parsed = JellyfishMatParser.parse(mat, "fallback", Instant.parse("2026-12-22T03:15:30Z"));

        assertThat(parsed.matchId()).isEqualTo("dance-test-0001");
        assertThat(parsed.gameMode()).isEqualTo(GameMode.TWO_PLAYER);
        assertThat(parsed.playedAt()).isEqualTo(Instant.parse("2026-12-22T03:15:30Z"));
        // White's dance roll 66: must NOT produce a CompletedTurn or consume Black's 41:
        assertThat(parsed.completedTurns()).hasSize(3);
        assertThat(parsed.completedTurns().get(0).player()).isEqualTo(Player.WHITE);
        assertThat(parsed.completedTurns().get(1).player()).isEqualTo(Player.BLACK);
        assertThat(parsed.completedTurns().get(2).player()).isEqualTo(Player.BLACK);
        assertThat(parsed.completedTurns().get(2).dice()).containsExactly(4, 1);
        assertThat(parsed.matchFinished()).isTrue();
        assertThat(parsed.winner()).isEqualTo(Player.WHITE);
        assertThat(parsed.whiteScore()).isEqualTo(3);
    }
}
