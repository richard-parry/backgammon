import React from 'react';
import {
  BAR_POINT,
  BEAR_OFF_POINT,
  BoardPreview,
  BoardTheme,
  CombinedMoveOption,
  GameState,
  MoveAnalysisResponse,
} from '../types/game';
import { GraphicalDice } from './GraphicalDice';

interface MistakePromptProps {
  analysis: MoveAnalysisResponse;
  canRedoTurn: boolean;
  showCorrectMove: boolean;
  onRedoMove: () => void;
  onKeepMove: () => void;
  onToggleShowCorrectMove: () => void;
}

interface CpuOutcomeNoticeProps {
  kind: 'double-refused' | 'resigned';
  wonMatch: boolean;
  gameNumber: number;
  matchLength: number;
  whiteScore: number;
  blackScore: number;
  message: string;
  onNextGame: () => void;
  onNewMatch: () => void;
}

interface BoardProps {
  game: GameState;
  boardTheme: BoardTheme;
  selectedFrom: number | null;
  onSelectPoint: (point: number) => void;
  disabled?: boolean;
  rollAnimKey: number;
  canRoll: boolean;
  onRoll: () => void;
  canDouble: boolean;
  onDouble: () => void;
  showDoubleResponse: boolean;
  onRespondDouble: (accept: boolean) => void;
  onUndo: () => void;
  onConfirm: () => void;
  isCpuTurn: boolean;
  loading: boolean;
  previewBoard?: BoardPreview | null;
  previewLabel?: string | null;
  onExitPreview?: () => void;
  mistakePrompt?: MistakePromptProps | null;
  cpuOutcomeNotice?: CpuOutcomeNoticeProps | null;
}

const TOP_LEFT_POINTS = [12, 13, 14, 15, 16, 17];
const TOP_RIGHT_POINTS = [18, 19, 20, 21, 22, 23];
const BOTTOM_LEFT_POINTS = [11, 10, 9, 8, 7, 6];
const BOTTOM_RIGHT_POINTS = [5, 4, 3, 2, 1, 0];

const MAX_VISIBLE_CHECKERS = 5;
const MAX_TRAY_INDIVIDUAL = 8;

export const Board: React.FC<BoardProps> = ({
  game,
  boardTheme,
  selectedFrom,
  onSelectPoint,
  disabled = false,
  rollAnimKey,
  canRoll,
  onRoll,
  canDouble,
  onDouble,
  showDoubleResponse,
  onRespondDouble,
  onUndo,
  onConfirm,
  isCpuTurn,
  loading,
  previewBoard = null,
  previewLabel = null,
  onExitPreview,
  mistakePrompt = null,
  cpuOutcomeNotice = null,
}) => {
  const isPreviewing = previewBoard !== null;
  const showMistakePrompt = !isPreviewing && Boolean(mistakePrompt);
  const showCpuOutcomeNotice = !isPreviewing && !showMistakePrompt && Boolean(cpuOutcomeNotice);
  const effectiveDisabled = disabled || isPreviewing;
  const displayPoints = previewBoard ? previewBoard.points : game.points;
  const displayWhiteBar = previewBoard ? previewBoard.whiteBar : game.whiteBar;
  const displayBlackBar = previewBoard ? previewBoard.blackBar : game.blackBar;
  const displayWhiteBorneOff = previewBoard ? previewBoard.whiteBorneOff : game.whiteBorneOff;
  const displayBlackBorneOff = previewBoard ? previewBoard.blackBorneOff : game.blackBorneOff;

  let whitePips = displayWhiteBar * 25;
  let blackPips = displayBlackBar * 25;
  for (let i = 0; i < displayPoints.length; i++) {
    const val = displayPoints[i];
    if (val > 0) {
      whitePips += val * (i + 1);
    } else if (val < 0) {
      blackPips += Math.abs(val) * (24 - i);
    }
  }

  const movableSources = effectiveDisabled
    ? new Set<number>()
    : new Set(game.legalMoves.map((m) => m.fromPoint));
  const targetDestinations = effectiveDisabled
    ? new Set<number>()
    : new Set(
        selectedFrom === null
          ? []
          : game.legalMoves.filter((m) => m.fromPoint === selectedFrom).map((m) => m.toPoint),
      );

  const combinedTargets = new Map<number, CombinedMoveOption>();
  if (!effectiveDisabled && selectedFrom !== null) {
    for (const opt of game.combinedMoveOptions ?? []) {
      if (opt.fromPoint === selectedFrom && !targetDestinations.has(opt.toPoint)) {
        combinedTargets.set(opt.toPoint, opt);
      }
    }
  }

  const doubleMakeTargets = new Set<number>();
  if (!effectiveDisabled && selectedFrom === null && game.status === 'WAITING_FOR_MOVE') {
    for (const opt of game.pointMakeOptions ?? []) {
      const val = displayPoints[opt.targetPoint];
      const ownPoint = game.currentTurn === 'WHITE' ? val > 0 : val < 0;
      if (!ownPoint || !movableSources.has(opt.targetPoint)) {
        doubleMakeTargets.add(opt.targetPoint);
      }
    }
  }

  const handlePointClick = (point: number) => {
    if (effectiveDisabled) return;
    onSelectPoint(point);
  };

  const renderCheckers = (count: number, isWhite: boolean) => {
    const absCount = Math.abs(count);
    const visible = Math.min(absCount, MAX_VISIBLE_CHECKERS);
    return Array.from({ length: visible }, (_, idx) => {
      const showBadge = idx === visible - 1 && absCount > MAX_VISIBLE_CHECKERS;
      return (
        <div
          key={idx}
          className={`checker ${isWhite ? 'checker-white' : 'checker-black'}`}
        >
          {showBadge ? <span className="checker-badge">{absCount}</span> : null}
        </div>
      );
    });
  };

  const renderRackCheckers = (count: number, isWhite: boolean) => {
    if (count === 0) {
      return <div className="rack-empty">0</div>;
    }
    if (count <= MAX_TRAY_INDIVIDUAL) {
      return (
        <div className="rack-stack">
          {Array.from({ length: count }, (_, idx) => (
            <div
              key={idx}
              className={`rack-checker ${isWhite ? 'rack-checker-white' : 'rack-checker-black'}`}
            />
          ))}
        </div>
      );
    }
    // Pile graphic with bold count when room runs out (> 8 checkers)
    const layerCount = 5;
    return (
      <div className="rack-pile" aria-label={`${count} borne off checkers`}>
        {Array.from({ length: layerCount }, (_, idx) => (
          <div
            key={idx}
            className={`rack-pile-layer ${isWhite ? 'rack-checker-white' : 'rack-checker-black'}`}
            style={{ transform: `translateY(${-idx * 4}px)` }}
          />
        ))}
        <span className={`rack-pile-count ${isWhite ? 'pile-count-white' : 'pile-count-black'}`}>
          {count}
        </span>
      </div>
    );
  };

  const renderPoint = (pointIndex: number, isTop: boolean) => {
    const value = displayPoints[pointIndex];
    const isSelected = !effectiveDisabled && selectedFrom === pointIndex;
    const isTarget = targetDestinations.has(pointIndex);
    const combinedOption = combinedTargets.get(pointIndex);
    const isCombinedTarget = combinedOption !== undefined;
    const isMovable = movableSources.has(pointIndex);
    const isDoubleTarget = doubleMakeTargets.has(pointIndex);
    const isDarkTriangle = pointIndex % 2 === 0;

    const classNames = [
      'point',
      isTop ? 'point-top' : 'point-bottom',
      isDarkTriangle ? 'point-dark' : 'point-light',
      isSelected ? 'point-selected' : '',
      isTarget ? 'point-target' : '',
      isCombinedTarget ? 'point-combined-target' : '',
      isDoubleTarget ? 'point-double-target' : '',
      isMovable && selectedFrom === null && !isDoubleTarget ? 'point-movable' : '',
    ]
      .filter(Boolean)
      .join(' ');

    const pointTitle = isCombinedTarget
      ? `Move using dice ${combinedOption.moves.map((m) => m.dieUsed).join(' + ')}`
      : isDoubleTarget
        ? 'Click to move 2 checkers here'
        : undefined;

    return (
      <button
        key={pointIndex}
        type="button"
        className={classNames}
        onClick={() => handlePointClick(pointIndex)}
        disabled={effectiveDisabled}
        aria-label={`Point ${pointIndex + 1}`}
        title={pointTitle}
      >
        <span className="point-number">{pointIndex + 1}</span>
        <div className={`checker-stack ${isTop ? 'stack-top' : 'stack-bottom'}`}>
          {value !== 0 ? renderCheckers(value, value > 0) : null}
        </div>
      </button>
    );
  };

  const barMovable = movableSources.has(BAR_POINT);
  const barSelected = !effectiveDisabled && selectedFrom === BAR_POINT;
  const canBearOff =
    targetDestinations.has(BEAR_OFF_POINT) || combinedTargets.has(BEAR_OFF_POINT);

  const showUndo = !effectiveDisabled && !isCpuTurn && game.canUndo;
  const showConfirm = !effectiveDisabled && !isCpuTurn && game.canConfirm;
  const showUndoLeft = showUndo && (showConfirm || game.diceOwner !== 'BLACK');
  const showUndoRight = showUndo && !showConfirm && game.diceOwner === 'BLACK';

  const showLeftOverlay = !isPreviewing && (canDouble || showDoubleResponse || showUndoLeft);
  const showRightOverlay = !isPreviewing && (canRoll || showConfirm || showUndoRight);

  const showDiceOnLeft =
    !isPreviewing && game.dice.length > 0 && game.diceOwner === 'BLACK' && !showLeftOverlay;
  const showDiceOnRight =
    !isPreviewing &&
    game.dice.length > 0 &&
    (game.diceOwner === 'WHITE' || game.diceOwner === null) &&
    !showRightOverlay;
  const isTurnDiceActive = game.status === 'WAITING_FOR_MOVE';

  const showCube = game.matchLength > 1;
  const cubeDisplayValue = game.cubeValue === 1 ? '1×' : String(game.cubeValue);

  const renderCube = (positionClass: string, ariaLabel: string) => (
    <div
      className={`bar-cube ${positionClass}`}
      aria-label={ariaLabel}
      title={ariaLabel}
    >
      <span className="bar-cube-value">{cubeDisplayValue}</span>
      {game.crawfordGame ? <span className="bar-cube-crawford">CR</span> : null}
    </div>
  );

  const themeStyle = {
    '--board-frame': boardTheme.frame,
    '--board-bar': boardTheme.bar,
    '--board-bar-selected': boardTheme.barSelected,
    '--board-tray-border': boardTheme.trayBorder,
    '--board-felt': boardTheme.felt,
    '--point-dark': boardTheme.pointDark,
    '--point-light': boardTheme.pointLight,
  } as React.CSSProperties;

  return (
    <div
      className={`board-wrapper ${disabled ? 'board-disabled' : ''} ${isPreviewing ? 'board-preview-mode' : ''}`}
      style={themeStyle}
    >
      {isPreviewing && previewLabel ? (
        <div className="board-preview-banner" role="status">
          <span>Viewing Preview: <strong>{previewLabel}</strong></span>
          {onExitPreview ? (
            <button type="button" className="btn preview-exit-btn" onClick={onExitPreview}>
              Return to Live Board
            </button>
          ) : null}
        </div>
      ) : null}
      <div className="board">
        {/* Left half of board: Double / Take-Drop / Undo button on felt, or Black's dice */}
        <div className="board-half">
          <div className="point-row">
            {TOP_LEFT_POINTS.map((p) => renderPoint(p, true))}
          </div>

          {!isPreviewing && canDouble ? (
            <div className="board-action-overlay">
              <button
                type="button"
                className="btn board-double-btn"
                onClick={onDouble}
                disabled={loading || isCpuTurn}
                title={`Double stakes to ${game.cubeValue * 2}`}
              >
                Double
              </button>
            </div>
          ) : !isPreviewing && showDoubleResponse ? (
            <div className="board-action-overlay">
              <div className="board-double-response">
                <div className="double-prompt">Double to {game.cubeValue * 2}?</div>
                <div className="double-response-actions">
                  <button
                    type="button"
                    className="btn btn-primary"
                    onClick={() => onRespondDouble(true)}
                    disabled={loading}
                  >
                    Take
                  </button>
                  <button
                    type="button"
                    className="btn btn-danger"
                    onClick={() => onRespondDouble(false)}
                    disabled={loading}
                  >
                    Drop
                  </button>
                </div>
              </div>
            </div>
          ) : showUndoLeft ? (
            <div className="board-action-overlay">
              <button
                type="button"
                className="btn board-undo-btn"
                onClick={onUndo}
                disabled={loading}
              >
                Undo
              </button>
            </div>
          ) : showDiceOnLeft ? (
            <GraphicalDice
              dice={game.dice}
              remainingDice={game.remainingDice}
              diceOwner={game.diceOwner}
              rollAnimKey={rollAnimKey}
              isTurnActive={isTurnDiceActive}
            />
          ) : null}

          <div className="point-row">
            {BOTTOM_LEFT_POINTS.map((p) => renderPoint(p, false))}
          </div>
        </div>

        {/* Center Bar: doubling cube at top (Black), middle (centered), or bottom (White) */}
        <button
          type="button"
          className={`bar ${barSelected ? 'bar-selected' : ''} ${barMovable ? 'bar-movable' : ''}`}
          onClick={() => handlePointClick(BAR_POINT)}
          disabled={effectiveDisabled}
          aria-label="Bar"
        >
          <div className="bar-cube-slot bar-cube-top">
            {showCube && game.cubeOwner === 'BLACK'
              ? renderCube(
                  'bar-cube-owned',
                  `Black owns the doubling cube (${game.cubeValue}x)`,
                )
              : null}
          </div>

          <div className="bar-section">
            <span className="bar-pip" title={`Black pip count: ${blackPips}`}>{blackPips} pip</span>
            <span className="bar-count">B: {displayBlackBar}</span>
            {renderCheckers(displayBlackBar, false)}
          </div>

          <div className="bar-middle">
            <div className="bar-label">BAR</div>
            {showCube && game.cubeOwner === null
              ? renderCube(
                  'bar-cube-centered',
                  game.crawfordGame
                    ? 'Crawford game — doubling disabled'
                    : `Doubling cube centered (${game.cubeValue}x)`,
                )
              : null}
          </div>

          <div className="bar-section">
            <span className="bar-count">W: {displayWhiteBar}</span>
            {renderCheckers(displayWhiteBar, true)}
            <span className="bar-pip" title={`White pip count: ${whitePips}`}>{whitePips} pip</span>
          </div>

          <div className="bar-cube-slot bar-cube-bottom">
            {showCube && game.cubeOwner === 'WHITE'
              ? renderCube(
                  'bar-cube-owned',
                  `White owns the doubling cube (${game.cubeValue}x)`,
                )
              : null}
          </div>
        </button>

        {/* Right half of board: roll / Confirm / Undo button on felt, or White's dice */}
        <div className="board-half">
          <div className="point-row">
            {TOP_RIGHT_POINTS.map((p) => renderPoint(p, true))}
          </div>

          {showConfirm ? (
            <div className="board-action-overlay">
              <button
                type="button"
                className="btn btn-primary board-confirm-btn roll-btn-pulse"
                onClick={onConfirm}
                disabled={loading}
              >
                Confirm
              </button>
            </div>
          ) : !isPreviewing && canRoll ? (
            <div className="board-action-overlay">
              <button
                type="button"
                className="btn btn-primary board-roll-btn roll-btn-pulse"
                onClick={onRoll}
                disabled={!canRoll}
              >
                roll
              </button>
            </div>
          ) : showUndoRight ? (
            <div className="board-action-overlay">
              <button
                type="button"
                className="btn board-undo-btn"
                onClick={onUndo}
                disabled={loading}
              >
                Undo
              </button>
            </div>
          ) : showDiceOnRight ? (
            <GraphicalDice
              dice={game.dice}
              remainingDice={game.remainingDice}
              diceOwner={game.diceOwner}
              rollAnimKey={rollAnimKey}
              isTurnActive={isTurnDiceActive}
            />
          ) : null}

          <div className="point-row">
            {BOTTOM_RIGHT_POINTS.map((p) => renderPoint(p, false))}
          </div>
        </div>

        {showMistakePrompt && mistakePrompt ? (() => {
          const { analysis, canRedoTurn, showCorrectMove, onRedoMove, onKeepMove, onToggleShowCorrectMove } = mistakePrompt;
          const explanation = analysis.explanation;
          const reasonItems: string[] = [];
          if (explanation?.reasons && explanation.reasons.length > 0) {
            reasonItems.push(...explanation.reasons.slice(0, 2));
          } else if (explanation?.simple) {
            const simpleCandidates = [
              explanation.simple.threat,
              explanation.simple.board,
              explanation.simple.race,
            ].filter((s) => s && s !== 'No significant impact.');
            reasonItems.push(...simpleCandidates.slice(0, 2));
          }
          if (reasonItems.length === 0 && explanation?.summary) {
            reasonItems.push(explanation.summary);
          }
          const hintText =
            explanation?.bestMoveHint ||
            explanation?.coachTip ||
            'Look for a safer or more constructive point-making play.';

          return (
            <div className="board-mistake-overlay" role="dialog" aria-label="Move mistake feedback">
              <div className={`board-mistake-card ${analysis.isBlunder ? 'mistake-card-blunder' : 'mistake-card-mistake'}`}>
                <div className="board-mistake-header">
                  <span className={`analysis-badge ${analysis.isBlunder ? 'badge-blunder' : 'badge-mistake'}`}>
                    {analysis.blunderLabel || 'Mistake'}
                  </span>
                  <span className="board-mistake-meta">
                    Played <strong>{analysis.playedMove.notation}</strong> · -{analysis.equityLoss.toFixed(3)} eq
                  </span>
                </div>

                {reasonItems.length > 0 ? (
                  <div className="board-mistake-section">
                    <div className="board-mistake-label">Why it was incorrect</div>
                    {reasonItems.length === 1 ? (
                      <p className="board-mistake-reasons">{reasonItems[0]}</p>
                    ) : (
                      <ul className="board-mistake-reasons">
                        {reasonItems.map((reason, idx) => (
                          <li key={idx}>{reason}</li>
                        ))}
                      </ul>
                    )}
                  </div>
                ) : null}

                <div className="board-mistake-section">
                  <div className="board-mistake-label">Hint</div>
                  <p className="board-mistake-hint">{hintText}</p>
                  {showCorrectMove ? (
                    <div className="board-mistake-best">
                      Best move: <strong>{analysis.bestMove.notation}</strong>
                    </div>
                  ) : null}
                </div>

                <div className="board-mistake-actions">
                  {canRedoTurn ? (
                    <button
                      type="button"
                      className="btn btn-primary"
                      onClick={onRedoMove}
                      disabled={loading}
                    >
                      Redo Move
                    </button>
                  ) : null}
                  <button
                    type="button"
                    className="btn"
                    onClick={onKeepMove}
                    disabled={loading}
                  >
                    Keep Move
                  </button>
                  <button
                    type="button"
                    className="btn board-mistake-reveal-btn"
                    onClick={onToggleShowCorrectMove}
                  >
                    {showCorrectMove ? 'Hide Best' : 'Show Best'}
                  </button>
                </div>
              </div>
            </div>
          );
        })() : null}

        {showCpuOutcomeNotice && cpuOutcomeNotice ? (
          <div className="board-mistake-overlay" role="dialog" aria-label="Game outcome notification">
            <div className="board-outcome-card">
              <div className="board-mistake-header">
                <span className="analysis-badge badge-best">
                  {cpuOutcomeNotice.wonMatch ? 'Match Won!' : 'Game Won'}
                </span>
                <span className="board-mistake-meta">
                  Game {cpuOutcomeNotice.gameNumber}
                </span>
              </div>

              <h3 className="board-outcome-title">
                {cpuOutcomeNotice.kind === 'double-refused'
                  ? 'CPU Refused Your Double'
                  : 'CPU Resigned'}
              </h3>
              <p className="board-outcome-message">{cpuOutcomeNotice.message}</p>

              <div className="board-outcome-score">
                <span className="board-outcome-score-meta">
                  {cpuOutcomeNotice.matchLength === 1
                    ? '1-Point Game'
                    : `Match to ${cpuOutcomeNotice.matchLength}`}
                </span>
                <div className="board-outcome-score-row">
                  <span className="board-outcome-score-item">
                    <span className="dot dot-white" /> White (You): <strong>{cpuOutcomeNotice.whiteScore}</strong>
                  </span>
                  <span className="board-outcome-score-item">
                    <span className="dot dot-black" /> Black (CPU): <strong>{cpuOutcomeNotice.blackScore}</strong>
                  </span>
                </div>
              </div>

              <div className="board-outcome-actions">
                {cpuOutcomeNotice.wonMatch ? (
                  <button
                    type="button"
                    className="btn btn-primary"
                    onClick={cpuOutcomeNotice.onNewMatch}
                    disabled={loading}
                  >
                    New Match
                  </button>
                ) : (
                  <button
                    type="button"
                    className="btn btn-primary"
                    onClick={cpuOutcomeNotice.onNextGame}
                    disabled={loading}
                  >
                    Next Game
                  </button>
                )}
              </div>
            </div>
          </div>
        ) : null}
      </div>

      {/* Graphical Bear-Off Rack */}
      <button
        type="button"
        className={`bear-off-tray ${canBearOff ? 'bear-off-target' : ''}`}
        onClick={() => handlePointClick(BEAR_OFF_POINT)}
        disabled={effectiveDisabled || !canBearOff}
        aria-label={`Bear off rack. Black ${displayBlackBorneOff} of 15, White ${displayWhiteBorneOff} of 15`}
      >
        <div className="rack-section">
          <div className="rack-header" title="Black borne off">
            <span className="dot dot-black" /> {displayBlackBorneOff}/15
          </div>
          <div className="rack-slot">
            {renderRackCheckers(displayBlackBorneOff, false)}
          </div>
        </div>

        <div className="rack-divider">
          <span className="tray-title">Bear Off</span>
          {canBearOff ? <span className="tray-hint">Click to bear off</span> : null}
        </div>

        <div className="rack-section">
          <div className="rack-slot">
            {renderRackCheckers(displayWhiteBorneOff, true)}
          </div>
          <div className="rack-header" title="White borne off">
            <span className="dot dot-white" /> {displayWhiteBorneOff}/15
          </div>
        </div>
      </button>
    </div>
  );
};
