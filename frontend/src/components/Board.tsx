import React from 'react';
import { BAR_POINT, BEAR_OFF_POINT, GameState } from '../types/game';
import { GraphicalDice } from './GraphicalDice';

interface BoardProps {
  game: GameState;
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
}

const TOP_LEFT_POINTS = [12, 13, 14, 15, 16, 17];
const TOP_RIGHT_POINTS = [18, 19, 20, 21, 22, 23];
const BOTTOM_LEFT_POINTS = [11, 10, 9, 8, 7, 6];
const BOTTOM_RIGHT_POINTS = [5, 4, 3, 2, 1, 0];

const MAX_VISIBLE_CHECKERS = 5;
const MAX_TRAY_INDIVIDUAL = 8;

export const Board: React.FC<BoardProps> = ({
  game,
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
}) => {
  const movableSources = disabled
    ? new Set<number>()
    : new Set(game.legalMoves.map((m) => m.fromPoint));
  const targetDestinations = disabled
    ? new Set<number>()
    : new Set(
        selectedFrom === null
          ? []
          : game.legalMoves.filter((m) => m.fromPoint === selectedFrom).map((m) => m.toPoint),
      );

  const doubleMakeTargets = new Set<number>();
  if (!disabled && selectedFrom === null && game.status === 'WAITING_FOR_MOVE') {
    for (const opt of game.pointMakeOptions ?? []) {
      const val = game.points[opt.targetPoint];
      const ownPoint = game.currentTurn === 'WHITE' ? val > 0 : val < 0;
      if (!ownPoint || !movableSources.has(opt.targetPoint)) {
        doubleMakeTargets.add(opt.targetPoint);
      }
    }
  }

  const handlePointClick = (point: number) => {
    if (disabled) return;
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
    const value = game.points[pointIndex];
    const isSelected = !disabled && selectedFrom === pointIndex;
    const isTarget = targetDestinations.has(pointIndex);
    const isMovable = movableSources.has(pointIndex);
    const isDoubleTarget = doubleMakeTargets.has(pointIndex);
    const isDarkTriangle = pointIndex % 2 === 0;

    const classNames = [
      'point',
      isTop ? 'point-top' : 'point-bottom',
      isDarkTriangle ? 'point-dark' : 'point-light',
      isSelected ? 'point-selected' : '',
      isTarget ? 'point-target' : '',
      isDoubleTarget ? 'point-double-target' : '',
      isMovable && selectedFrom === null && !isDoubleTarget ? 'point-movable' : '',
    ]
      .filter(Boolean)
      .join(' ');

    return (
      <button
        key={pointIndex}
        type="button"
        className={classNames}
        onClick={() => handlePointClick(pointIndex)}
        disabled={disabled}
        aria-label={`Point ${pointIndex + 1}`}
        title={isDoubleTarget ? 'Click to move 2 checkers here' : undefined}
      >
        <span className="point-number">{pointIndex + 1}</span>
        <div className={`checker-stack ${isTop ? 'stack-top' : 'stack-bottom'}`}>
          {value !== 0 ? renderCheckers(value, value > 0) : null}
        </div>
      </button>
    );
  };

  const barMovable = movableSources.has(BAR_POINT);
  const barSelected = !disabled && selectedFrom === BAR_POINT;
  const canBearOff = targetDestinations.has(BEAR_OFF_POINT);

  const showUndo = !disabled && !isCpuTurn && game.canUndo;
  const showConfirm = !disabled && !isCpuTurn && game.canConfirm;
  const showUndoLeft = showUndo && (showConfirm || game.diceOwner !== 'BLACK');
  const showUndoRight = showUndo && !showConfirm && game.diceOwner === 'BLACK';

  const showLeftOverlay = canDouble || showDoubleResponse || showUndoLeft;
  const showRightOverlay = canRoll || showConfirm || showUndoRight;

  const showDiceOnLeft =
    game.dice.length > 0 && game.diceOwner === 'BLACK' && !showLeftOverlay;
  const showDiceOnRight =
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

  return (
    <div className={`board-wrapper ${disabled ? 'board-disabled' : ''}`}>
      <div className="board">
        {/* Left half of board: Double / Take-Drop / Undo button on felt, or Black's dice */}
        <div className="board-half">
          <div className="point-row">
            {TOP_LEFT_POINTS.map((p) => renderPoint(p, true))}
          </div>

          {canDouble ? (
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
          ) : showDoubleResponse ? (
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
          disabled={disabled}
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
            <span className="bar-count">B: {game.blackBar}</span>
            {renderCheckers(game.blackBar, false)}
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
            <span className="bar-count">W: {game.whiteBar}</span>
            {renderCheckers(game.whiteBar, true)}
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
          ) : canRoll ? (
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
      </div>

      {/* Graphical Bear-Off Rack */}
      <button
        type="button"
        className={`bear-off-tray ${canBearOff ? 'bear-off-target' : ''}`}
        onClick={() => handlePointClick(BEAR_OFF_POINT)}
        disabled={disabled || !canBearOff}
        aria-label={`Bear off rack. Black ${game.blackBorneOff} of 15, White ${game.whiteBorneOff} of 15`}
      >
        <div className="rack-section">
          <div className="rack-header">
            <span className="dot dot-black" /> Black {game.blackBorneOff}/15
          </div>
          <div className="rack-slot">
            {renderRackCheckers(game.blackBorneOff, false)}
          </div>
        </div>

        <div className="rack-divider">
          <span className="tray-title">Bear Off</span>
          {canBearOff ? <span className="tray-hint">Click to bear off</span> : null}
        </div>

        <div className="rack-section">
          <div className="rack-slot">
            {renderRackCheckers(game.whiteBorneOff, true)}
          </div>
          <div className="rack-header">
            <span className="dot dot-white" /> White {game.whiteBorneOff}/15
          </div>
        </div>
      </button>
    </div>
  );
};
