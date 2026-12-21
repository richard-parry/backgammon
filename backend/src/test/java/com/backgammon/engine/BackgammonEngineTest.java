package com.backgammon.engine;

import com.backgammon.model.CpuLevel;
import com.backgammon.model.GameMode;
import com.backgammon.model.GameState;
import com.backgammon.model.GameStatus;
import com.backgammon.model.MoveRequest;
import com.backgammon.model.Player;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BackgammonEngineTest {

    @Test
    void initialBoardHasStandardSetup() {
        BackgammonEngine engine = new BackgammonEngine("game-1");
        GameState state = engine.toState();

        assertThat(state.currentTurn()).isEqualTo(Player.WHITE);
        assertThat(state.status()).isEqualTo(GameStatus.WAITING_FOR_ROLL);
        assertThat(state.points()[23]).isEqualTo(2);
        assertThat(state.points()[12]).isEqualTo(5);
        assertThat(state.points()[7]).isEqualTo(3);
        assertThat(state.points()[5]).isEqualTo(5);
        assertThat(state.points()[0]).isEqualTo(-2);
        assertThat(state.points()[11]).isEqualTo(-5);
        assertThat(state.points()[16]).isEqualTo(-3);
        assertThat(state.points()[18]).isEqualTo(-5);
    }

    @Test
    void doublesProvideFourRemainingDice() {
        BackgammonEngine engine = new BackgammonEngine("game-2");
        GameState state = engine.rollDice(3, 3);

        assertThat(state.status()).isEqualTo(GameStatus.WAITING_FOR_MOVE);
        assertThat(state.dice()).containsExactly(3, 3);
        assertThat(state.remainingDice()).containsExactly(3, 3, 3, 3);
        assertThat(state.legalMoves()).isNotEmpty();
    }

    @Test
    void completingAllDiceMovesSwitchesTurn() {
        BackgammonEngine engine = new BackgammonEngine("game-3");
        engine.rollDice(3, 1);

        // White moves 7 -> 4 (die 3), then 5 -> 4 (die 1)
        GameState afterFirst = engine.applyMove(new MoveRequest(7, 4));
        assertThat(afterFirst.currentTurn()).isEqualTo(Player.WHITE);
        assertThat(afterFirst.remainingDice()).containsExactly(1);
        assertThat(afterFirst.points()[7]).isEqualTo(2);
        assertThat(afterFirst.points()[4]).isEqualTo(1);

        GameState afterSecond = engine.applyMove(new MoveRequest(5, 4));
        assertThat(afterSecond.currentTurn()).isEqualTo(Player.WHITE);
        assertThat(afterSecond.status()).isEqualTo(GameStatus.WAITING_FOR_CONFIRM);
        assertThat(afterSecond.canConfirm()).isTrue();
        assertThat(afterSecond.canUndo()).isTrue();
        assertThat(afterSecond.points()[5]).isEqualTo(4);
        assertThat(afterSecond.points()[4]).isEqualTo(2);

        GameState afterConfirm = engine.confirmTurn();
        assertThat(afterConfirm.currentTurn()).isEqualTo(Player.BLACK);
        assertThat(afterConfirm.status()).isEqualTo(GameStatus.WAITING_FOR_ROLL);
        assertThat(afterConfirm.canConfirm()).isFalse();
        assertThat(afterConfirm.canUndo()).isFalse();
    }

    @Test
    void illegalMoveThrowsException() {
        BackgammonEngine engine = new BackgammonEngine("game-4");
        engine.rollDice(2, 5);

        // Point 18 has 5 black checkers (blocked)
        assertThatThrownBy(() -> engine.applyMove(new MoveRequest(23, 18)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Illegal move");
    }

    @Test
    void matchLengthValidationAccepts1357AndRejectsOthers() {
        for (int valid : new int[]{1, 3, 5, 7}) {
            BackgammonEngine engine = new BackgammonEngine("ml-" + valid, GameMode.TWO_PLAYER, CpuLevel.INTERMEDIATE, valid);
            assertThat(engine.getMatchLength()).isEqualTo(valid);
        }

        assertThatThrownBy(() -> new BackgammonEngine("ml-2", GameMode.TWO_PLAYER, CpuLevel.INTERMEDIATE, 2))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BackgammonEngine("ml-4", GameMode.TWO_PLAYER, CpuLevel.INTERMEDIATE, 4))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void doublingCubeLifecycleAndCrawfordRuleWorkProperly() {
        // 1-point game never allows doubling
        BackgammonEngine single = new BackgammonEngine("dbl-1", GameMode.TWO_PLAYER, CpuLevel.INTERMEDIATE, 1);
        assertThat(single.toState().canDouble()).isFalse();
        assertThatThrownBy(single::offerDouble).isInstanceOf(IllegalStateException.class);

        // 3-point match: doubling is NOT allowed before the very first roll of the game
        BackgammonEngine match = new BackgammonEngine("dbl-3", GameMode.TWO_PLAYER, CpuLevel.INTERMEDIATE, 3);
        assertThat(match.toState().canDouble()).isFalse();
        assertThat(match.isOpeningRollCompleted()).isFalse();
        assertThatThrownBy(match::offerDouble).isInstanceOf(IllegalStateException.class);

        // Complete opening turn for White (3-1: make 5-point) and confirm
        match.rollDice(3, 1);
        match.applyMove(new MoveRequest(7, 4));
        match.applyMove(new MoveRequest(5, 4));
        match.confirmTurn();

        // Now it is Black's turn after opening roll -> doubling is allowed
        assertThat(match.isOpeningRollCompleted()).isTrue();
        assertThat(match.getCurrentTurn()).isEqualTo(Player.BLACK);
        assertThat(match.toState().canDouble()).isTrue();

        GameState offered = match.offerDouble();
        assertThat(offered.status()).isEqualTo(GameStatus.WAITING_FOR_DOUBLE_RESPONSE);
        assertThat(offered.doubleOfferedBy()).isEqualTo(Player.BLACK);

        // White accepts: cube doubles to 2, owned by White, Black to roll and cannot double again
        GameState accepted = match.respondToDouble(true);
        assertThat(accepted.status()).isEqualTo(GameStatus.WAITING_FOR_ROLL);
        assertThat(accepted.cubeValue()).isEqualTo(2);
        assertThat(accepted.cubeOwner()).isEqualTo(Player.WHITE);
        assertThat(accepted.currentTurn()).isEqualTo(Player.BLACK);
        assertThat(accepted.canDouble()).isFalse();

        // Complete Black's turn so White can offer double to 4
        match.rollDice(3, 1);
        match.applyMove(new MoveRequest(16, 19));
        match.applyMove(new MoveRequest(18, 19));
        match.confirmTurn();
        assertThat(match.getCurrentTurn()).isEqualTo(Player.WHITE);
        assertThat(match.toState().canDouble()).isTrue();

        match.offerDouble();
        GameState dropped = match.respondToDouble(false);
        assertThat(dropped.status()).isEqualTo(GameStatus.GAME_OVER);
        assertThat(dropped.gameWinner()).isEqualTo(Player.WHITE);
        assertThat(dropped.whiteScore()).isEqualTo(2);
        assertThat(dropped.blackScore()).isEqualTo(0);
        assertThat(dropped.winner()).isNull();

        // Next game is Crawford (White is 1 away from winning 3-pt match) -> doubling disabled even after opening roll
        GameState crawford = match.startNextGame();
        assertThat(crawford.gameNumber()).isEqualTo(2);
        assertThat(crawford.crawfordGame()).isTrue();
        assertThat(crawford.canDouble()).isFalse();
        assertThat(crawford.cubeValue()).isEqualTo(1);
        match.rollDice(3, 1);
        match.applyMove(new MoveRequest(7, 4));
        match.applyMove(new MoveRequest(5, 4));
        match.confirmTurn();
        assertThat(match.toState().canDouble()).isFalse();
    }

    @Test
    void pointMakeOptionsAndMoveBatchWorkAndUndoRevertsWholeBatch() {
        BackgammonEngine engine = new BackgammonEngine("batch-1");
        GameState rolled = engine.rollDice(3, 1);

        // Point index 4 (canonical 5-point) can be made with 7->4 and 5->4
        var option = rolled.pointMakeOptions().stream()
                .filter(o -> o.targetPoint() == 4)
                .findFirst()
                .orElseThrow();
        assertThat(option.moves()).hasSize(2);

        List<MoveRequest> batch = option.moves().stream()
                .map(m -> new MoveRequest(m.fromPoint(), m.toPoint()))
                .toList();
        GameState afterBatch = engine.applyMoveBatch(batch);
        assertThat(afterBatch.status()).isEqualTo(GameStatus.WAITING_FOR_CONFIRM);
        assertThat(afterBatch.points()[4]).isEqualTo(2);
        assertThat(afterBatch.points()[7]).isEqualTo(2);
        assertThat(afterBatch.points()[5]).isEqualTo(4);
        assertThat(afterBatch.canUndo()).isTrue();

        // Single undo reverts the entire 2-checker batch play
        GameState afterUndo = engine.undoLastMove();
        assertThat(afterUndo.status()).isEqualTo(GameStatus.WAITING_FOR_MOVE);
        assertThat(afterUndo.points()[4]).isEqualTo(0);
        assertThat(afterUndo.points()[7]).isEqualTo(3);
        assertThat(afterUndo.points()[5]).isEqualTo(5);
        assertThat(afterUndo.remainingDice()).containsExactly(3, 1);
        assertThat(afterUndo.canUndo()).isFalse();
    }

    @Test
    void doublesPointMakeOptionsAllowTwoCheckersFromSamePoint() {
        BackgammonEngine engine = new BackgammonEngine("batch-dbl");
        GameState rolled = engine.rollDice(4, 4);

        // White can move two checkers from 12 -> 8 (index 8) using two 4s
        var option = rolled.pointMakeOptions().stream()
                .filter(o -> o.targetPoint() == 8)
                .findFirst()
                .orElseThrow();
        assertThat(option.moves()).hasSize(2);
        GameState after = engine.applyMoveBatch(option.moves().stream()
                .map(m -> new MoveRequest(m.fromPoint(), m.toPoint()))
                .toList());
        assertThat(after.points()[8]).isEqualTo(2);
        assertThat(after.points()[12]).isEqualTo(3);
        assertThat(after.remainingDice()).containsExactly(4, 4);
    }

    @Test
    void rollDiceRecordsDiceOwnerEvenWhenTurnPasses() {
        BackgammonEngine engine = new BackgammonEngine("owner-1", GameMode.TWO_PLAYER, CpuLevel.INTERMEDIATE, 3);
        GameState rolled = engine.rollDice(4, 2);
        assertThat(rolled.diceOwner()).isEqualTo(Player.WHITE);
        assertThat(rolled.dice()).containsExactly(4, 2);
    }
}
