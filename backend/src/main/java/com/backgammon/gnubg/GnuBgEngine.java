package com.backgammon.gnubg;

import com.backgammon.gnubg.GnuBgModels.GnuBgEval;
import com.backgammon.gnubg.GnuBgModels.PositionAnalysis;
import com.backgammon.gnubg.GnuBgModels.PositionClass;
import com.backgammon.gnubg.GnuBgModels.RankedMove;
import com.backgammon.model.MoveOption;
import com.backgammon.model.MoveRequest;
import com.backgammon.model.Player;
import com.backgammon.strategy.BoardSnapshot;
import com.backgammon.strategy.BoardSnapshot.TurnCandidate;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static com.backgammon.gnubg.GnuBgInputs.NUM_INPUTS;
import static com.backgammon.gnubg.GnuBgInputs.NUM_OUTPUTS;
import static com.backgammon.gnubg.GnuBgInputs.NUM_PRUNING_INPUTS;
import static com.backgammon.gnubg.GnuBgInputs.NUM_RACE_INPUTS;
import static com.backgammon.gnubg.GnuBgInputs.OUTPUT_LOSEBACKGAMMON;
import static com.backgammon.gnubg.GnuBgInputs.OUTPUT_LOSEGAMMON;
import static com.backgammon.gnubg.GnuBgInputs.OUTPUT_WIN;
import static com.backgammon.gnubg.GnuBgInputs.OUTPUT_WINBACKGAMMON;
import static com.backgammon.gnubg.GnuBgInputs.OUTPUT_WINGAMMON;

/**
 * Pure-Java GNU Backgammon neural network engine loading the official {@code gnubg.wd}
 * binary weights file (6 networks: contact, race, crashed + 3 pruning nets).
 */
@Component
public class GnuBgEngine {

    private static final String WEIGHTS_RESOURCE = "/gnubg/gnubg.wd";
    private static final float WEIGHTS_MAGIC_BINARY = 472.3782f;
    private static final float WEIGHTS_VERSION_BINARY = 1.0f;
    private static final int CHECKERS_PER_PLAYER = 15;
    private static final int ONE_PLY_PRUNE_THRESHOLD = 10;
    private static final int ONE_PLY_PRUNE_KEEP = 8;
    private static final int ONE_PLY_CANDIDATE_LIMIT = 8;

    private final GnuBgNeuralNet nnContact;
    private final GnuBgNeuralNet nnRace;
    private final GnuBgNeuralNet nnCrashed;
    private final GnuBgNeuralNet nnpContact;
    private final GnuBgNeuralNet nnpCrashed;
    private final GnuBgNeuralNet nnpRace;

    public GnuBgEngine() {
        byte[] bytes = loadResourceBytes(WEIGHTS_RESOURCE);
        ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);

        float magic = buffer.getFloat();
        float version = buffer.getFloat();
        if (Math.abs(magic - WEIGHTS_MAGIC_BINARY) > 1e-2f || Math.abs(version - WEIGHTS_VERSION_BINARY) > 1e-3f) {
            throw new IllegalStateException(
                    "Unexpected gnubg.wd header: magic=" + magic + " version=" + version
            );
        }

        // Exact order from eval.c EvalInitialise():
        this.nnContact = GnuBgNeuralNet.readBinary(buffer);
        this.nnRace = GnuBgNeuralNet.readBinary(buffer);
        this.nnCrashed = GnuBgNeuralNet.readBinary(buffer);
        this.nnpContact = GnuBgNeuralNet.readBinary(buffer);
        this.nnpCrashed = GnuBgNeuralNet.readBinary(buffer);
        this.nnpRace = GnuBgNeuralNet.readBinary(buffer);

        if (buffer.hasRemaining()) {
            throw new IllegalStateException("Unexpected trailing bytes in gnubg.wd: " + buffer.remaining());
        }
    }

    private static byte[] loadResourceBytes(String path) {
        try (InputStream is = GnuBgEngine.class.getResourceAsStream(path)) {
            if (is == null) {
                throw new IllegalStateException("Missing GNU Backgammon weights resource: " + path);
            }
            return is.readAllBytes();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to load GNU Backgammon weights: " + path, ex);
        }
    }

    public int[] getNetworkSummary() {
        return new int[]{
                nnContact.getInputCount(), nnContact.getHiddenCount(),
                nnRace.getInputCount(), nnRace.getHiddenCount(),
                nnCrashed.getInputCount(), nnCrashed.getHiddenCount(),
                nnpContact.getInputCount(), nnpContact.getHiddenCount(),
                nnpCrashed.getInputCount(), nnpCrashed.getHiddenCount(),
                nnpRace.getInputCount(), nnpRace.getHiddenCount()
        };
    }

    /**
     * Converts a {@link BoardSnapshot} into GNU Backgammon's {@code TanBoard anBoard[2][25]} format:
     * {@code anBoard[1]} = player on roll (0 = 1-point .. 23 = 24-point, 24 = bar),
     * {@code anBoard[0]} = opponent from opponent's own perspective.
     */
    public static int[][] toGnuBgBoard(BoardSnapshot snapshot, Player playerOnRoll) {
        int[][] anBoard = new int[2][25];
        int[] pts = snapshot.getPoints();

        if (playerOnRoll == Player.WHITE) {
            // anBoard[1] = WHITE (moves 23 -> 0, home 0..5)
            for (int i = 0; i < 24; i++) {
                if (pts[i] > 0) {
                    anBoard[1][i] = pts[i];
                } else if (pts[i] < 0) {
                    anBoard[0][23 - i] = -pts[i];
                }
            }
            anBoard[1][24] = snapshot.getBarCount(Player.WHITE);
            anBoard[0][24] = snapshot.getBarCount(Player.BLACK);
        } else {
            // anBoard[1] = BLACK (moves 0 -> 23, home 18..23 -> canonical 0..5)
            for (int i = 0; i < 24; i++) {
                if (pts[i] < 0) {
                    anBoard[1][23 - i] = -pts[i];
                } else if (pts[i] > 0) {
                    anBoard[0][i] = pts[i];
                }
            }
            anBoard[1][24] = snapshot.getBarCount(Player.BLACK);
            anBoard[0][24] = snapshot.getBarCount(Player.WHITE);
        }
        return anBoard;
    }

    public static PositionClass classifyPosition(int[][] anBoard) {
        int nOppBack = -1;
        for (int i = 24; i >= 0; --i) {
            if (anBoard[0][i] > 0) {
                nOppBack = i;
                break;
            }
        }
        int nBack = -1;
        for (int i = 24; i >= 0; --i) {
            if (anBoard[1][i] > 0) {
                nBack = i;
                break;
            }
        }
        if (nBack < 0 || nOppBack < 0) {
            return PositionClass.OVER;
        }

        if (nBack + nOppBack > 22) {
            final int n = 6;
            for (int side = 0; side < 2; side++) {
                int[] board = anBoard[side];
                int tot = 0;
                for (int i = 0; i < 25; i++) {
                    tot += board[i];
                }
                if (tot <= n) {
                    return PositionClass.CRASHED;
                }
                if (board[0] > 1) {
                    if (tot <= n + board[0]) {
                        return PositionClass.CRASHED;
                    }
                    if ((1 + tot - (board[0] + board[1])) <= n && board[1] > 1) {
                        return PositionClass.CRASHED;
                    }
                } else if (tot <= n + (board[1] - 1)) {
                    return PositionClass.CRASHED;
                }
            }
            return PositionClass.CONTACT;
        }

        return PositionClass.RACE;
    }

    public GnuBgEval evaluatePosition(BoardSnapshot board, Player playerOnRoll) {
        int[][] anBoard = toGnuBgBoard(board, playerOnRoll);
        return evaluateBoard(anBoard);
    }

    public GnuBgEval evaluateBoard(int[][] anBoard) {
        PositionClass pc = classifyPosition(anBoard);
        float[] arOutput = new float[NUM_OUTPUTS];

        switch (pc) {
            case OVER -> evalOver(anBoard, arOutput);
            case RACE -> {
                float[] inputs = new float[NUM_RACE_INPUTS];
                GnuBgInputs.calculateRaceInputs(anBoard, inputs);
                nnRace.evaluate(inputs, new float[nnRace.getHiddenCount()], arOutput);
                sanityCheck(anBoard, arOutput);
            }
            case CRASHED -> {
                float[] inputs = new float[NUM_INPUTS];
                GnuBgInputs.calculateCrashedInputs(anBoard, inputs);
                nnCrashed.evaluate(inputs, new float[nnCrashed.getHiddenCount()], arOutput);
                sanityCheck(anBoard, arOutput);
            }
            case CONTACT -> {
                float[] inputs = new float[NUM_INPUTS];
                GnuBgInputs.calculateContactInputs(anBoard, inputs);
                nnContact.evaluate(inputs, new float[nnContact.getHiddenCount()], arOutput);
                sanityCheck(anBoard, arOutput);
            }
        }

        double eq = utility(arOutput);
        return new GnuBgEval(
                arOutput[OUTPUT_WIN],
                arOutput[OUTPUT_WINGAMMON],
                arOutput[OUTPUT_WINBACKGAMMON],
                arOutput[OUTPUT_LOSEGAMMON],
                arOutput[OUTPUT_LOSEBACKGAMMON],
                eq,
                pc
        );
    }

    /**
     * Fast pruning equity estimate using GNUbg's compact pruning nets ({@code nnpContact},
     * {@code nnpCrashed}, {@code nnpRace}).
     */
    public double evaluatePruningEquity(int[][] anBoard) {
        PositionClass pc = classifyPosition(anBoard);
        float[] arOutput = new float[NUM_OUTPUTS];
        if (pc == PositionClass.OVER) {
            evalOver(anBoard, arOutput);
            return utility(arOutput);
        }

        float[] inputs = new float[NUM_PRUNING_INPUTS];
        GnuBgInputs.baseInputs(anBoard, inputs);
        GnuBgNeuralNet net = switch (pc) {
            case RACE -> nnpRace;
            case CRASHED -> nnpCrashed;
            default -> nnpContact;
        };
        net.evaluate(inputs, new float[net.getHiddenCount()], arOutput);
        return utility(arOutput);
    }

    /**
     * Evaluates a resulting board after {@code mover} has completed their move (so the opponent
     * is now on roll) and inverts the equity back to {@code mover}'s perspective.
     */
    public GnuBgEval evaluateAfterMove(BoardSnapshot afterMove, Player mover) {
        int[][] oppBoard = toGnuBgBoard(afterMove, mover.opponent());
        GnuBgEval oppEval = evaluateBoard(oppBoard);
        return oppEval.invert();
    }

    /**
     * 1-ply GNU Backgammon evaluation: averages the mover's equity over all 21 opponent dice rolls,
     * assuming the opponent chooses their highest-equity response on each roll.
     */
    public GnuBgEval evaluateAfterMove1Ply(BoardSnapshot afterMove, Player mover) {
        int[][] oppBoard = toGnuBgBoard(afterMove, mover.opponent());
        PositionClass rootClass = classifyPosition(oppBoard);
        if (rootClass == PositionClass.OVER) {
            return evaluateBoard(oppBoard).invert();
        }

        Player opponent = mover.opponent();
        double totalWeight = 0.0;
        double sumWin = 0.0;
        double sumWg = 0.0;
        double sumWbg = 0.0;
        double sumLg = 0.0;
        double sumLbg = 0.0;
        double sumEq = 0.0;

        for (int r1 = 1; r1 <= 6; r1++) {
            for (int r2 = r1; r2 <= 6; r2++) {
                double weight = (r1 == r2) ? (1.0 / 36.0) : (2.0 / 36.0);
                List<Integer> oppDice = (r1 == r2)
                        ? List.of(r1, r1, r1, r1)
                        : List.of(r1, r2);

                List<TurnCandidate> oppTurns = afterMove.generateLegalTurns(opponent, oppDice);
                GnuBgEval evalForMover;
                if (oppTurns.isEmpty()) {
                    // Opponent dances; mover gets the roll right back
                    evalForMover = evaluatePosition(afterMove, mover);
                } else {
                    GnuBgEval bestOppEval = findBestOpponentResponse(oppTurns, opponent);
                    evalForMover = bestOppEval.invert();
                }

                totalWeight += weight;
                sumWin += weight * evalForMover.winProb();
                sumWg += weight * evalForMover.winGammonProb();
                sumWbg += weight * evalForMover.winBackgammonProb();
                sumLg += weight * evalForMover.loseGammonProb();
                sumLbg += weight * evalForMover.loseBackgammonProb();
                sumEq += weight * evalForMover.equity();
            }
        }

        return new GnuBgEval(
                sumWin / totalWeight,
                sumWg / totalWeight,
                sumWbg / totalWeight,
                sumLg / totalWeight,
                sumLbg / totalWeight,
                sumEq / totalWeight,
                rootClass
        );
    }

    private GnuBgEval findBestOpponentResponse(List<TurnCandidate> oppTurns, Player opponent) {
        List<TurnCandidate> toEvaluate = oppTurns;
        if (oppTurns.size() > ONE_PLY_PRUNE_THRESHOLD) {
            record Pruned(TurnCandidate turn, double pruneEq) {
            }
            List<Pruned> pruned = new ArrayList<>(oppTurns.size());
            for (TurnCandidate turn : oppTurns) {
                // Evaluate after opponent moves (from mover's perspective) and negate for opponent
                int[][] moverBoard = toGnuBgBoard(turn.resultingBoard(), opponent.opponent());
                double oppPruneEq = -evaluatePruningEquity(moverBoard);
                pruned.add(new Pruned(turn, oppPruneEq));
            }
            pruned.sort(Comparator.comparingDouble(Pruned::pruneEq).reversed());
            int keep = Math.min(ONE_PLY_PRUNE_KEEP, pruned.size());
            toEvaluate = new ArrayList<>(keep);
            for (int i = 0; i < keep; i++) {
                toEvaluate.add(pruned.get(i).turn());
            }
        }

        GnuBgEval best = null;
        for (TurnCandidate turn : toEvaluate) {
            GnuBgEval eval = evaluateAfterMove(turn.resultingBoard(), opponent);
            if (best == null || eval.equity() > best.equity()) {
                best = eval;
            }
        }
        return best;
    }

    /**
     * Analyzes all legal turn candidates from {@code startBoard} for {@code player} and {@code dice},
     * optionally refining the top candidates (plus the played move) with 1-ply lookahead.
     */
    public PositionAnalysis analyzeTurn(
            BoardSnapshot startBoard,
            Player player,
            List<Integer> dice,
            List<MoveOption> playedMoves,
            int plies
    ) {
        List<Integer> expandedDice = expandDice(dice);
        List<TurnCandidate> legalTurns = startBoard.generateLegalTurns(player, expandedDice);
        PositionClass rootClass = classifyPosition(toGnuBgBoard(startBoard, player));

        if (legalTurns.isEmpty()) {
            return new PositionAnalysis(player, List.copyOf(dice), plies, rootClass, List.of(), null, null, 0.0);
        }

        BoardSnapshot playedResult = startBoard.copy();
        for (MoveOption move : playedMoves) {
            playedResult.applyMove(player, move);
        }

        // Initial 0-ply scoring of all legal turns
        List<MutableCandidate> scored = new ArrayList<>(legalTurns.size());
        int playedIdx = -1;
        for (int i = 0; i < legalTurns.size(); i++) {
            TurnCandidate tc = legalTurns.get(i);
            GnuBgEval eval = evaluateAfterMove(tc.resultingBoard(), player);
            boolean isPlayed = tc.resultingBoard().matches(playedResult);
            MutableCandidate mc = new MutableCandidate(tc, eval, isPlayed);
            scored.add(mc);
            if (isPlayed) {
                playedIdx = i;
            }
        }

        // Fallback if played moves sequence wasn't matched verbatim (e.g., partial bear-off)
        if (playedIdx < 0 && !playedMoves.isEmpty()) {
            for (int i = 0; i < scored.size(); i++) {
                if (scored.get(i).candidate.moves().equals(playedMoves)) {
                    scored.get(i).isPlayed = true;
                    playedIdx = i;
                    break;
                }
            }
        }

        scored.sort(Comparator.comparingDouble((MutableCandidate c) -> c.eval.equity()).reversed());

        // Optional 1-ply refinement on top candidates (and always include the played move)
        int effectivePlies = Math.max(0, Math.min(1, plies));
        if (effectivePlies >= 1 && scored.size() > 1) {
            int limit = Math.min(ONE_PLY_CANDIDATE_LIMIT, scored.size());
            List<MutableCandidate> toRefine = new ArrayList<>(limit + 1);
            boolean playedIncluded = false;
            for (int i = 0; i < limit; i++) {
                MutableCandidate mc = scored.get(i);
                toRefine.add(mc);
                if (mc.isPlayed) {
                    playedIncluded = true;
                }
            }
            if (!playedIncluded) {
                for (int i = limit; i < scored.size(); i++) {
                    if (scored.get(i).isPlayed) {
                        toRefine.add(scored.get(i));
                        break;
                    }
                }
            }

            for (MutableCandidate mc : toRefine) {
                mc.eval = evaluateAfterMove1Ply(mc.candidate.resultingBoard(), player);
                mc.refined = true;
            }

            // Re-sort refined candidates ahead of unrefined 0-ply tail (preserve order inside each group)
            scored.sort((a, b) -> {
                if (a.refined != b.refined) {
                    return a.refined ? -1 : 1;
                }
                return Double.compare(b.eval.equity(), a.eval.equity());
            });
        }

        List<RankedMove> ranked = new ArrayList<>(scored.size());
        RankedMove bestMove = null;
        RankedMove playedMove = null;

        for (int i = 0; i < scored.size(); i++) {
            MutableCandidate mc = scored.get(i);
            String notation = formatTurnNotation(startBoard, player, mc.candidate.moves());
            RankedMove rm = new RankedMove(i + 1, mc.candidate.moves(), notation, mc.candidate.resultingBoard(), mc.eval);
            ranked.add(rm);
            if (i == 0) {
                bestMove = rm;
            }
            if (mc.isPlayed && playedMove == null) {
                playedMove = rm;
            }
        }

        // If played move somehow wasn't among generated maximal candidates, evaluate it directly
        if (playedMove == null) {
            GnuBgEval playedEval = effectivePlies >= 1
                    ? evaluateAfterMove1Ply(playedResult, player)
                    : evaluateAfterMove(playedResult, player);
            String notation = formatTurnNotation(startBoard, player, playedMoves);
            playedMove = new RankedMove(ranked.size() + 1, List.copyOf(playedMoves), notation, playedResult, playedEval);
        }

        double equityLoss = bestMove != null
                ? Math.max(0.0, bestMove.eval().equity() - playedMove.eval().equity())
                : 0.0;

        return new PositionAnalysis(player, List.copyOf(dice), effectivePlies, rootClass, ranked, bestMove, playedMove, equityLoss);
    }

    /**
     * Evaluates all legal moves for the current {@code remainingDice} (already expanded)
     * and returns the top-ranked candidates before the player moves.
     */
    public PositionAnalysis suggestMoves(
            BoardSnapshot board,
            Player player,
            List<Integer> remainingDice,
            int plies
    ) {
        List<TurnCandidate> legalTurns = board.generateLegalTurns(player, remainingDice);
        PositionClass rootClass = classifyPosition(toGnuBgBoard(board, player));

        if (legalTurns.isEmpty()) {
            return new PositionAnalysis(player, List.copyOf(remainingDice), plies, rootClass, List.of(), null, null, 0.0);
        }

        List<MutableCandidate> scored = new ArrayList<>(legalTurns.size());
        for (TurnCandidate tc : legalTurns) {
            GnuBgEval eval = evaluateAfterMove(tc.resultingBoard(), player);
            scored.add(new MutableCandidate(tc, eval, false));
        }
        scored.sort(Comparator.comparingDouble((MutableCandidate c) -> c.eval.equity()).reversed());

        int effectivePlies = Math.max(0, Math.min(1, plies));
        if (effectivePlies >= 1 && scored.size() > 1) {
            int limit = Math.min(ONE_PLY_CANDIDATE_LIMIT, scored.size());
            for (int i = 0; i < limit; i++) {
                MutableCandidate mc = scored.get(i);
                mc.eval = evaluateAfterMove1Ply(mc.candidate.resultingBoard(), player);
                mc.refined = true;
            }
            scored.sort((a, b) -> {
                if (a.refined != b.refined) {
                    return a.refined ? -1 : 1;
                }
                return Double.compare(b.eval.equity(), a.eval.equity());
            });
        }

        List<RankedMove> ranked = new ArrayList<>(scored.size());
        for (int i = 0; i < scored.size(); i++) {
            MutableCandidate mc = scored.get(i);
            String notation = formatTurnNotation(board, player, mc.candidate.moves());
            ranked.add(new RankedMove(i + 1, mc.candidate.moves(), notation, mc.candidate.resultingBoard(), mc.eval));
        }
        RankedMove bestMove = ranked.get(0);
        return new PositionAnalysis(player, List.copyOf(remainingDice), effectivePlies, rootClass, ranked, bestMove, null, 0.0);
    }

    public static String formatTurnNotation(BoardSnapshot startBoard, Player player, List<MoveOption> moves) {
        if (moves == null || moves.isEmpty()) {
            return "(no move)";
        }
        BoardSnapshot sim = startBoard.copy();
        record NotationPart(int fromSort, int toSort, String text) {
        }
        List<NotationPart> rawParts = new ArrayList<>(moves.size());
        for (MoveOption move : moves) {
            boolean isHit = false;
            if (move.toPoint() != MoveRequest.BEAR_OFF) {
                int targetVal = sim.getPoints()[move.toPoint()];
                isHit = player == Player.WHITE ? targetVal == -1 : targetVal == 1;
            }
            int fromCanon = move.fromPoint() == MoveRequest.BAR
                    ? 25
                    : BoardSnapshot.toCanonical(player, move.fromPoint());
            int toCanon = move.toPoint() == MoveRequest.BEAR_OFF
                    ? 0
                    : BoardSnapshot.toCanonical(player, move.toPoint());
            String fromStr = move.fromPoint() == MoveRequest.BAR ? "bar" : String.valueOf(fromCanon);
            String toStr = move.toPoint() == MoveRequest.BEAR_OFF ? "off" : String.valueOf(toCanon);
            rawParts.add(new NotationPart(fromCanon, toCanon, fromStr + "/" + toStr + (isHit ? "*" : "")));
            sim.applyMove(player, move);
        }

        // Standard backgammon notation lists moves from highest point (bar=25) to lowest (off=0)
        rawParts.sort(Comparator.comparingInt(NotationPart::fromSort).reversed()
                .thenComparing(Comparator.comparingInt(NotationPart::toSort).reversed()));
        List<String> parts = rawParts.stream().map(NotationPart::text).toList();

        // Group identical moves, e.g. "13/11 13/11" -> "13/11(2)"
        List<String> grouped = new ArrayList<>();
        for (String part : parts) {
            if (!grouped.isEmpty()) {
                String prev = grouped.get(grouped.size() - 1);
                if (prev.equals(part)) {
                    grouped.set(grouped.size() - 1, part + "(2)");
                    continue;
                }
                if (prev.startsWith(part + "(") && prev.endsWith(")")) {
                    String numStr = prev.substring(part.length() + 1, prev.length() - 1);
                    try {
                        int count = Integer.parseInt(numStr);
                        grouped.set(grouped.size() - 1, part + "(" + (count + 1) + ")");
                        continue;
                    } catch (NumberFormatException ignored) {
                        // fall through
                    }
                }
            }
            grouped.add(part);
        }
        return String.join(" ", grouped);
    }

    private static List<Integer> expandDice(List<Integer> dice) {
        if (dice.size() == 2 && dice.get(0).equals(dice.get(1))) {
            int d = dice.get(0);
            return List.of(d, d, d, d);
        }
        return List.copyOf(dice);
    }

    private static void evalOver(int[][] anBoard, float[] arOutput) {
        boolean oppEmpty = true;
        for (int i = 0; i < 25; i++) {
            if (anBoard[0][i] > 0) {
                oppEmpty = false;
                break;
            }
        }
        if (oppEmpty) {
            arOutput[OUTPUT_WIN] = 0.0f;
            arOutput[OUTPUT_WINGAMMON] = 0.0f;
            arOutput[OUTPUT_WINBACKGAMMON] = 0.0f;
            int count = 0;
            for (int i = 0; i < 25; i++) {
                count += anBoard[1][i];
            }
            if (count == CHECKERS_PER_PLAYER) {
                arOutput[OUTPUT_LOSEGAMMON] = 1.0f;
                for (int i = 18; i < 25; i++) {
                    if (anBoard[1][i] > 0) {
                        arOutput[OUTPUT_LOSEBACKGAMMON] = 1.0f;
                        return;
                    }
                }
                arOutput[OUTPUT_LOSEBACKGAMMON] = 0.0f;
            } else {
                arOutput[OUTPUT_LOSEGAMMON] = 0.0f;
                arOutput[OUTPUT_LOSEBACKGAMMON] = 0.0f;
            }
            return;
        }

        boolean playerEmpty = true;
        for (int i = 0; i < 25; i++) {
            if (anBoard[1][i] > 0) {
                playerEmpty = false;
                break;
            }
        }
        if (playerEmpty) {
            arOutput[OUTPUT_WIN] = 1.0f;
            arOutput[OUTPUT_LOSEGAMMON] = 0.0f;
            arOutput[OUTPUT_LOSEBACKGAMMON] = 0.0f;
            int count = 0;
            for (int i = 0; i < 25; i++) {
                count += anBoard[0][i];
            }
            if (count == CHECKERS_PER_PLAYER) {
                arOutput[OUTPUT_WINGAMMON] = 1.0f;
                for (int i = 18; i < 25; i++) {
                    if (anBoard[0][i] > 0) {
                        arOutput[OUTPUT_WINBACKGAMMON] = 1.0f;
                        return;
                    }
                }
                arOutput[OUTPUT_WINBACKGAMMON] = 0.0f;
            } else {
                arOutput[OUTPUT_WINGAMMON] = 0.0f;
                arOutput[OUTPUT_WINBACKGAMMON] = 0.0f;
            }
        }
    }

    private static void sanityCheck(int[][] anBoard, float[] arOutput) {
        if (arOutput[OUTPUT_WIN] < 0.0f) {
            arOutput[OUTPUT_WIN] = 0.0f;
        } else if (arOutput[OUTPUT_WIN] > 1.0f) {
            arOutput[OUTPUT_WIN] = 1.0f;
        }

        int[] ac = new int[2];
        int[] anBack = new int[2];
        int[] anCross = new int[2];
        int[] anGammonCross = {1, 1};

        for (int j = 0; j < 2; j++) {
            int nciq = 0;
            for (int i = 0; i < 6; i++) {
                if (anBoard[j][i] > 0) {
                    anBack[j] = i;
                    nciq += anBoard[j][i];
                }
            }
            ac[j] = nciq;
            anCross[j] = nciq;

            nciq = 0;
            for (int i = 6; i < 12; i++) {
                if (anBoard[j][i] > 0) {
                    anBack[j] = i;
                    nciq += anBoard[j][i];
                }
            }
            ac[j] += nciq;
            anCross[j] += 2 * nciq;
            anGammonCross[j] += nciq;

            nciq = 0;
            for (int i = 12; i < 18; i++) {
                if (anBoard[j][i] > 0) {
                    anBack[j] = i;
                    nciq += anBoard[j][i];
                }
            }
            ac[j] += nciq;
            anCross[j] += 3 * nciq;
            anGammonCross[j] += 2 * nciq;

            nciq = 0;
            for (int i = 18; i < 24; i++) {
                if (anBoard[j][i] > 0) {
                    anBack[j] = i;
                    nciq += anBoard[j][i];
                }
            }
            ac[j] += nciq;
            anCross[j] += 4 * nciq;
            anGammonCross[j] += 3 * nciq;

            if (anBoard[j][24] > 0) {
                anBack[j] = 24;
                ac[j] += anBoard[j][24];
                anCross[j] += 5 * anBoard[j][24];
                anGammonCross[j] += 4 * anBoard[j][24];
            }
        }

        boolean fContact = (anBack[0] + anBack[1]) >= 24;
        int[] anMaxTurns = new int[2];
        if (!fContact) {
            for (int i = 0; i < 2; i++) {
                anMaxTurns[i] = anCross[i] * 2;
            }
            if (anMaxTurns[1] == 0) {
                anMaxTurns[1] = 1;
            }
        }

        if (!fContact && anCross[0] > 4 * (anMaxTurns[1] - 1)) {
            arOutput[OUTPUT_WIN] = 1.0f;
        }
        if (ac[0] < 15) {
            arOutput[OUTPUT_WINGAMMON] = 0.0f;
            arOutput[OUTPUT_WINBACKGAMMON] = 0.0f;
        } else if (!fContact) {
            if (anCross[1] > 8 * anGammonCross[0]) {
                arOutput[OUTPUT_WINGAMMON] = 0.0f;
            } else if (anGammonCross[0] > 4 * (anMaxTurns[1] - 1)) {
                arOutput[OUTPUT_WINGAMMON] = 1.0f;
            }
            if (anBack[0] < 18) {
                arOutput[OUTPUT_WINBACKGAMMON] = 0.0f;
            }
        }

        if (!fContact && anCross[1] > 4 * anMaxTurns[0]) {
            arOutput[OUTPUT_WIN] = 0.0f;
        }
        if (ac[1] < 15) {
            arOutput[OUTPUT_LOSEGAMMON] = 0.0f;
            arOutput[OUTPUT_LOSEBACKGAMMON] = 0.0f;
        } else if (!fContact) {
            if (anCross[0] > 8 * anGammonCross[1] - 4) {
                arOutput[OUTPUT_LOSEGAMMON] = 0.0f;
            } else if (anGammonCross[1] > 4 * anMaxTurns[0]) {
                arOutput[OUTPUT_LOSEGAMMON] = 1.0f;
            }
            if (anBack[1] < 18) {
                arOutput[OUTPUT_LOSEBACKGAMMON] = 0.0f;
            }
        }

        if (arOutput[OUTPUT_WINGAMMON] > arOutput[OUTPUT_WIN]) {
            arOutput[OUTPUT_WINGAMMON] = arOutput[OUTPUT_WIN];
        }
        float lose = 1.0f - arOutput[OUTPUT_WIN];
        if (arOutput[OUTPUT_LOSEGAMMON] > lose) {
            arOutput[OUTPUT_LOSEGAMMON] = lose;
        }
        if (arOutput[OUTPUT_WINBACKGAMMON] > arOutput[OUTPUT_WINGAMMON]) {
            arOutput[OUTPUT_WINBACKGAMMON] = arOutput[OUTPUT_WINGAMMON];
        }
        if (arOutput[OUTPUT_LOSEBACKGAMMON] > arOutput[OUTPUT_LOSEGAMMON]) {
            arOutput[OUTPUT_LOSEBACKGAMMON] = arOutput[OUTPUT_LOSEGAMMON];
        }

        if (fContact) {
            float noise = 1.0f / 10000.0f;
            for (int i = OUTPUT_WINGAMMON; i < NUM_OUTPUTS; i++) {
                if (arOutput[i] < noise) {
                    arOutput[i] = 0.0f;
                }
            }
        }
    }

    public static double utility(float[] ar) {
        return ar[OUTPUT_WIN] * 2.0 - 1.0
                + (ar[OUTPUT_WINGAMMON] - ar[OUTPUT_LOSEGAMMON])
                + (ar[OUTPUT_WINBACKGAMMON] - ar[OUTPUT_LOSEBACKGAMMON]);
    }

    private static final class MutableCandidate {
        final TurnCandidate candidate;
        GnuBgEval eval;
        boolean isPlayed;
        boolean refined;

        MutableCandidate(TurnCandidate candidate, GnuBgEval eval, boolean isPlayed) {
            this.candidate = candidate;
            this.eval = eval;
            this.isPlayed = isPlayed;
        }
    }
}
