import React from 'react';
import { CPU_LEVEL_OPTIONS, GameState } from '../types/game';

interface ControlsProps {
  game: GameState;
  loading: boolean;
  isCpuTurn: boolean;
  onReset: () => void;
  onNewGame: () => void;
  onNextGame: () => void;
}

export const Controls: React.FC<ControlsProps> = ({
  game,
  loading,
  isCpuTurn,
  onReset,
  onNewGame,
  onNextGame,
}) => {
  const isOnePlayer = game.gameMode === 'ONE_PLAYER';
  const cpuLevelLabel =
    CPU_LEVEL_OPTIONS.find((opt) => opt.value === game.cpuLevel)?.label ?? game.cpuLevel;

  const formatPlayer = (player: 'WHITE' | 'BLACK') => {
    if (!isOnePlayer) return player;
    return player === 'WHITE' ? 'WHITE (You)' : 'BLACK (CPU)';
  };

  const activeBadge = game.winner
    ? `Winner: ${formatPlayer(game.winner)}`
    : game.gameWinner
      ? `Game Winner: ${formatPlayer(game.gameWinner)}`
      : game.status === 'WAITING_FOR_DOUBLE_RESPONSE' && game.doubleOfferedBy
        ? `Double: ${formatPlayer(game.doubleOfferedBy)}`
        : `Turn: ${formatPlayer(game.currentTurn)}`;

  return (
    <div className="controls">
      <div className="turn-info">
        <span
          className={`turn-badge ${
            game.currentTurn === 'WHITE' ? 'badge-white' : 'badge-black'
          }`}
        >
          {activeBadge}
        </span>
        <div className="status-details">
          <div className="status-line">
            <span className="status-text">
              {isCpuTurn
                ? game.status === 'WAITING_FOR_DOUBLE_RESPONSE'
                  ? 'CPU considering double...'
                  : 'CPU thinking...'
                : game.status === 'WAITING_FOR_CONFIRM'
                  ? game.lastMessage
                  : game.lastMessage}
            </span>
            <span className="mode-pill">
              {isOnePlayer ? `1P · CPU ${cpuLevelLabel}` : '2P Local'}
            </span>
          </div>
          {isOnePlayer && game.lastCpuStrategy ? (
            <span className="cpu-strategy-tag">Strategy: {game.lastCpuStrategy}</span>
          ) : null}
        </div>
      </div>

      <div className="match-scoreboard" aria-label="Match scoreboard">
        <span className="score-meta">
          {game.matchLength === 1 ? '1-Pt Game' : `Match to ${game.matchLength}`}
          {game.matchLength > 1 ? ` · G${game.gameNumber}` : ''}
        </span>
        <div className="score-chips">
          <span className="score-chip">
            <span className="dot dot-white" /> {game.whiteScore}
          </span>
          <span className="score-sep">–</span>
          <span className="score-chip">
            <span className="dot dot-black" /> {game.blackScore}
          </span>
        </div>
        {game.crawfordGame ? <span className="crawford-badge">Crawford</span> : null}
      </div>

      <div className="action-buttons">
        {game.status === 'GAME_OVER' ? (
          <button
            type="button"
            className="btn btn-primary"
            onClick={onNextGame}
            disabled={loading}
          >
            Next Game
          </button>
        ) : null}
        <button type="button" className="btn" onClick={onReset} disabled={loading}>
          {game.matchLength > 1 ? 'Reset Match' : 'Reset Board'}
        </button>
        <button type="button" className="btn" onClick={onNewGame} disabled={loading}>
          New Game
        </button>
      </div>
    </div>
  );
};
