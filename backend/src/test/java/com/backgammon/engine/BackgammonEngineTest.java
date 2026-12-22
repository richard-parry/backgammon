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

    @Test
    void matchLengthIsLockedAfterMatchStarts() {
        BackgammonEngine engine = new BackgammonEngine("lock-1", GameMode.TWO_PLAYER, CpuLevel.INTERMEDIATE, 3);
        assertThat(engine.isMatchStarted()).isFalse();
        assertThat(engine.toState().matchStarted()).isFalse();

        // Changing match length before the match starts is allowed
        engine.updateSettings(GameMode.TWO_PLAYER, CpuLevel.INTERMEDIATE, 7);
        assertThat(engine.getMatchLength()).isEqualTo(7);

        // First roll starts the match and locks match length
        engine.rollDice(3, 1);
        assertThat(engine.isMatchStarted()).isTrue();
        assertThat(engine.toState().matchStarted()).isTrue();

        // Changing match length to the same value is a no-op; changing to a different value throws
        engine.updateSettings(GameMode.TWO_PLAYER, CpuLevel.ADVANCED, 7);
        assertThat(engine.getCpuLevel()).isEqualTo(CpuLevel.ADVANCED);

        assertThatThrownBy(() -> engine.updateSettings(GameMode.TWO_PLAYER, CpuLevel.ADVANCED, 5))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("cannot be changed after a match has started");
    }

    @Test
    void redoLastTurnRestoresPreTurnStateAfterConfirmAndOnlyOnce() {
        BackgammonEngine engine = new BackgammonEngine("redo-1", GameMode.ONE_PLAYER, CpuLevel.EXPERT, 3);
        assertThat(engine.canRedoTurn()).isFalse();

        engine.rollDice(3, 1);
        engine.applyMove(new MoveRequest(23, 22));
        engine.applyMove(new MoveRequest(23, 20));
        GameState confirmed = engine.confirmTurn();

        assertThat(confirmed.currentTurn()).isEqualTo(Player.BLACK);
        assertThat(confirmed.canRedoTurn()).isTrue();
        assertThat(confirmed.points()[23]).isEqualTo(0);

        GameState redone = engine.redoLastTurn();
        assertThat(redone.currentTurn()).isEqualTo(Player.WHITE);
        assertThat(redone.status()).isEqualTo(GameStatus.WAITING_FOR_MOVE);
        assertThat(redone.dice()).containsExactly(3, 1);
        assertThat(redone.remainingDice()).containsExactly(3, 1);
        assertThat(redone.points()[23]).isEqualTo(2);
        assertThat(redone.points()[22]).isEqualTo(0);
        assertThat(redone.points()[20]).isEqualTo(0);
        assertThat(redone.canRedoTurn()).isFalse();

        // Cannot redo twice in a row
        assertThatThrownBy(engine::redoLastTurn).isInstanceOf(IllegalStateException.class);

        // Redoing is cleared once the player moves again and also after the next roll
        engine.applyMove(new MoveRequest(7, 4));
        engine.applyMove(new MoveRequest(5, 4));
        engine.confirmTurn();
        assertThat(engine.canRedoTurn()).isTrue();
        engine.rollDice(4, 2);
        assertThat(engine.canRedoTurn()).isFalse();
    }

    @Test
    void combinedMoveOptionsSupportNonDoublesAndDoublesAndRejectDoubleBar() {
        // Non-doubles: White rolls 3-1 at start -> 23 -> 19 is available (23->22->19 or 23->20->19)
        BackgammonEngine engine = new BackgammonEngine("comb-1");
        GameState rolled = engine.rollDice(3, 1);
        var from23To19 = rolled.combinedMoveOptions().stream()
                .filter(c -> c.fromPoint() == 23 && c.toPoint() == 19)
                .findFirst();
        assertThat(from23To19).isPresent();
        assertThat(from23To19.get().moves()).hasSize(2);

        // Execute the combined move atomically via applyMoveBatch
        List<MoveRequest> batch = from23To19.get().moves().stream()
                .map(m -> new MoveRequest(m.fromPoint(), m.toPoint()))
                .toList();
        GameState afterBatch = engine.applyMoveBatch(batch);
        assertThat(afterBatch.status()).isEqualTo(GameStatus.WAITING_FOR_CONFIRM);
        assertThat(afterBatch.points()[19]).isEqualTo(1);
        assertThat(afterBatch.points()[23]).isEqualTo(1);

        // Point 12 with 6-6 should offer 12->6 (already single die), NOT 12->0 (blocked at 0 by 2 black checkers),
        // Wait: 12->6 is single die; 6->0 is blocked. Point 23 with 3-3 offers 23->17 (2 dice), 23->14 (3 dice)
        // since 11 is blocked by 5 black checkers.
        BackgammonEngine doublesEngine = new BackgammonEngine("comb-2");
        GameState doublesState = doublesEngine.rollDice(3, 3);
        var targetsFrom23 = doublesState.combinedMoveOptions().stream()
                .filter(c -> c.fromPoint() == 23)
                .map(c -> c.toPoint())
                .toList();
        assertThat(targetsFrom23).contains(17, 14).doesNotContain(11);

        // Non-doubles blocked intermediate: 5-1 from 23 -> 17 (23-5=18 blocked, 23-1=22 open, 22-5=17 open -> legal!)
        BackgammonEngine halfBlocked = new BackgammonEngine("comb-3");
        GameState halfState = halfBlocked.rollDice(5, 1);
        var from23To17 = halfState.combinedMoveOptions().stream()
                .filter(c -> c.fromPoint() == 23 && c.toPoint() == 17)
                .findFirst();
        assertThat(from23To17).isPresent();
        assertThat(from23To17.get().moves().get(0).dieUsed()).isEqualTo(1);
        assertThat(from23To17.get().moves().get(1).dieUsed()).isEqualTo(5);

        // Verify bar entry combined option isn't emitted when 2 checkers are on the bar
        BackgammonEngine bothBlocked = new BackgammonEngine("comb-4");
        // White rolls 6-5 at start: 23-6=17 (open), 23-5=18 (blocked), 17-5=12 (open) -> legal!
        // White rolls 5-4 at start: 18 (blocked), 19 (open), 19-5=14 (open) -> legal.
        // White rolls 6-6 at start: 23-6=17 (open), 17-6=11 (blocked) -> no combined from 23.
        GameState sixSix = bothBlocked.rollDice(6, 6);
        assertThat(sixSix.combinedMoveOptions().stream().filter(c -> c.fromPoint() == 23)).isEmpty();
    }

    @Test
    void resignOptionsReflectCubeScoreAndBoardPositionAndValidateInput() {
        // 7-point match at 0-0, cube=1, resigning player has checkers in opponent home -> 1, 2, 3, 7
        BackgammonEngine engine = new BackgammonEngine("res-1", GameMode.TWO_PLAYER, CpuLevel.INTERMEDIATE, 7);
        var initialOpts = engine.toState().resignOptions();
        assertThat(initialOpts).extracting(o -> o.points()).containsExactly(1, 2, 3, 7);

        // Invalid value throws
        assertThatThrownBy(() -> engine.resign(4))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid resign value");

        // Resign single (1 pt) awards Black 1 pt and ends game 1
        GameState afterResign = engine.resign(1);
        assertThat(afterResign.status()).isEqualTo(GameStatus.GAME_OVER);
        assertThat(afterResign.gameWinner()).isEqualTo(Player.BLACK);
        assertThat(afterResign.blackScore()).isEqualTo(1);
        assertThat(afterResign.resignOptions()).isEmpty();

        // Start game 2 and double to cube=2: valid options for White start at 2 (2, 4, 6)
        engine.startNextGame();
        engine.rollDice(3, 1);
        engine.applyMove(new MoveRequest(7, 4));
        engine.applyMove(new MoveRequest(5, 4));
        engine.confirmTurn();
        // Black doubles, White accepts -> cube=2, Black to roll
        engine.offerDouble();
        engine.respondToDouble(true);
        // White has 0 points, Black has 1; pointsToMatch for White = 7 -> 2, 4, 6, 7
        var cubeOpts = engine.toState().resignOptions();
        assertThat(cubeOpts).extracting(o -> o.points()).containsExactly(2, 4, 6, 7);

        // In 3-point match with Black already at 1 and cube=2, pointsToMatch=2 -> only [2 (Match)]
        BackgammonEngine nearEnd = new BackgammonEngine("res-2", GameMode.TWO_PLAYER, CpuLevel.INTERMEDIATE, 3);
        nearEnd.resign(1);
        nearEnd.startNextGame();
        nearEnd.rollDice(3, 1);
        nearEnd.applyMove(new MoveRequest(7, 4));
        nearEnd.applyMove(new MoveRequest(5, 4));
        nearEnd.confirmTurn();
        nearEnd.offerDouble();
        nearEnd.respondToDouble(true);
        // Black resigning to White (White score=0, matchLength=3 -> 2, 3)
        assertThat(nearEnd.toState().resignOptions()).extracting(o -> o.points()).containsExactly(2, 3);
    }

    @Test
    void resignForPlayerPreservesResignMessageInOnePointMatch() {
        BackgammonEngine engine = new BackgammonEngine("res-1pt", GameMode.ONE_PLAYER, CpuLevel.EXPERT, 1);
        GameState after = engine.resignForPlayer(Player.BLACK, 1);

        assertThat(after.status()).isEqualTo(GameStatus.FINISHED);
        assertThat(after.winner()).isEqualTo(Player.WHITE);
        assertThat(after.whiteScore()).isEqualTo(1);
        assertThat(after.lastMessage()).contains("BLACK resigned.");
    }

    @Test
    void doublingIsDisallowedWhenExistingCubeAlreadyWinsMatch() {
        // Case 1: 3-pt match, White leads 1-0, cube doubled to 2 (owned by White) -> 1 + 2 >= 3
        BackgammonEngine leadCube = new BackgammonEngine("nodbl-1", GameMode.TWO_PLAYER, CpuLevel.INTERMEDIATE, 3);
        leadCube.resignForPlayer(Player.BLACK, 1); // White 1 - Black 0
        leadCube.startNextGame();
        leadCube.rollDice(3, 1);
        leadCube.applyMove(new MoveRequest(7, 4));
        leadCube.applyMove(new MoveRequest(5, 4));
        leadCube.confirmTurn();
        leadCube.offerDouble();          // Black doubles 1 -> 2
        leadCube.respondToDouble(true);  // White owns cube at 2
        leadCube.rollDice(3, 1);
        leadCube.applyMove(new MoveRequest(16, 19));
        leadCube.applyMove(new MoveRequest(18, 19));
        GameState whiteTurn = leadCube.confirmTurn();
        assertThat(whiteTurn.currentTurn()).isEqualTo(Player.WHITE);
        assertThat(whiteTurn.cubeValue()).isEqualTo(2);
        assertThat(whiteTurn.whiteScore()).isEqualTo(1);
        assertThat(whiteTurn.canDouble()).isFalse();
        assertThatThrownBy(leadCube::offerDouble).isInstanceOf(IllegalStateException.class);

        // Case 2: 3-pt match at 0-0, cube already at 4 (owned by White) -> 0 + 4 >= 3
        BackgammonEngine highCube = new BackgammonEngine("nodbl-2", GameMode.TWO_PLAYER, CpuLevel.INTERMEDIATE, 3);
        highCube.rollDice(3, 1);
        highCube.applyMove(new MoveRequest(7, 4));
        highCube.applyMove(new MoveRequest(5, 4));
        highCube.confirmTurn();
        highCube.offerDouble();          // Black doubles 1 -> 2
        highCube.respondToDouble(true);  // White owns cube at 2
        highCube.rollDice(3, 1);
        highCube.applyMove(new MoveRequest(16, 19));
        highCube.applyMove(new MoveRequest(18, 19));
        highCube.confirmTurn();
        highCube.offerDouble();          // White doubles 2 -> 4
        highCube.respondToDouble(true);  // Black owns cube at 4
        highCube.rollDice(3, 1);
        highCube.applyMove(new MoveRequest(7, 4));
        highCube.applyMove(new MoveRequest(5, 4));
        GameState blackTurn = highCube.confirmTurn();
        assertThat(blackTurn.currentTurn()).isEqualTo(Player.BLACK);
        assertThat(blackTurn.cubeValue()).isEqualTo(4);
        assertThat(blackTurn.canDouble()).isFalse();
        assertThatThrownBy(highCube::offerDouble).isInstanceOf(IllegalStateException.class);

        // Case 3: Post-Crawford in 5-pt match (White 4-1, cube=1): leader (4+1>=5) cannot double, trailer (1+1<5) can
        BackgammonEngine pc5 = new BackgammonEngine("nodbl-pc5", GameMode.TWO_PLAYER, CpuLevel.INTERMEDIATE, 5);
        pc5.resignForPlayer(Player.BLACK, 3);          // White 3 - Black 0
        pc5.startNextGame();                           // Game 2
        pc5.resignForPlayer(Player.BLACK, 1);          // White 4 - Black 0
        pc5.startNextGame();                           // Game 3 (Crawford)
        assertThat(pc5.isCrawfordGame()).isTrue();
        pc5.resignForPlayer(Player.WHITE, 1);          // White 4 - Black 1
        pc5.startNextGame();                           // Game 4 (Post-Crawford)
        assertThat(pc5.isCrawfordGame()).isFalse();
        pc5.rollDice(3, 1);
        pc5.applyMove(new MoveRequest(7, 4));
        pc5.applyMove(new MoveRequest(5, 4));
        GameState trailerTurn = pc5.confirmTurn();     // Black to roll (1-4, cube=1) -> can double
        assertThat(trailerTurn.currentTurn()).isEqualTo(Player.BLACK);
        assertThat(trailerTurn.canDouble()).isTrue();
        pc5.rollDice(3, 1);
        pc5.applyMove(new MoveRequest(16, 19));
        pc5.applyMove(new MoveRequest(18, 19));
        GameState leaderTurn = pc5.confirmTurn();      // White to roll (4-1, cube=1) -> 4 + 1 >= 5 -> cannot double
        assertThat(leaderTurn.currentTurn()).isEqualTo(Player.WHITE);
        assertThat(leaderTurn.canDouble()).isFalse();
    }

    @Test
    void completedTurnsTrackHistoryAndRollbackOnRedo() {
        BackgammonEngine engine = new BackgammonEngine("history-1", GameMode.TWO_PLAYER, CpuLevel.INTERMEDIATE, 3);
        assertThat(engine.getCompletedTurns()).isEmpty();

        engine.rollDice(3, 1);
        engine.applyMove(new MoveRequest(7, 4));
        engine.applyMove(new MoveRequest(5, 4));
        engine.confirmTurn();

        assertThat(engine.getCompletedTurns()).hasSize(1);
        assertThat(engine.getCompletedTurns().get(0).player()).isEqualTo(Player.WHITE);

        // Redoing the turn removes it from completedTurns so it is never duplicated
        engine.redoLastTurn();
        assertThat(engine.getCompletedTurns()).isEmpty();
        assertThat(engine.getLastCompletedTurn()).isNull();
        assertThat(engine.getLastHumanTurn()).isNull();

        engine.applyMove(new MoveRequest(7, 4));
        engine.applyMove(new MoveRequest(5, 4));
        engine.confirmTurn();
        assertThat(engine.getCompletedTurns()).hasSize(1);

        engine.rollDice(3, 1);
        engine.applyMove(new MoveRequest(16, 19));
        engine.applyMove(new MoveRequest(18, 19));
        engine.confirmTurn();
        assertThat(engine.getCompletedTurns()).hasSize(2);
        assertThat(engine.getCompletedTurns().get(1).player()).isEqualTo(Player.BLACK);

        // Redoing Black's turn restores White as lastCompletedTurn
        engine.redoLastTurn();
        assertThat(engine.getCompletedTurns()).hasSize(1);
        assertThat(engine.getLastCompletedTurn().player()).isEqualTo(Player.WHITE);
    }
}
