import React from 'react';
import { GameState } from '../types/game';

interface ControlsProps {
  game: GameState;
  loading: boolean;
  isCpuTurn: boolean;
  onReset: () => void;
  onNewGame: () => void;
  onNextGame: () => void;
  onOpenResign: () => void;
  onOpenStudyReport?: () => void;
  canStudyReport?: boolean;
}

export const Controls: React.FC<ControlsProps> = ({
  game,
  loading,
  isCpuTurn,
  onReset,
  onNewGame,
  onNextGame,
  onOpenResign,
  onOpenStudyReport,
  canStudyReport = true,
}) => {
  const isOnePlayer = game.gameMode === 'ONE_PLAYER';

  const formatPlayer = (player: 'WHITE' | 'BLACK') => {
    if (!isOnePlayer) return player === 'WHITE' ? 'White' : 'Black';
    return player === 'WHITE' ? 'White (You)' : 'Black (CPU)';
  };

  const formatWinner = (player: 'WHITE' | 'BLACK') => {
    if (!isOnePlayer) return player === 'WHITE' ? 'White Wins' : 'Black Wins';
    return player === 'WHITE' ? 'You Win' : 'CPU Wins';
  };

  const activeBadge = game.winner
    ? formatWinner(game.winner)
    : game.gameWinner
      ? formatWinner(game.gameWinner)
      : game.status === 'WAITING_FOR_DOUBLE_RESPONSE' && game.doubleOfferedBy
        ? `Double: ${formatPlayer(game.doubleOfferedBy)}`
        : formatPlayer(game.currentTurn);

  const statusText = (() => {
    if (isCpuTurn) {
      return game.status === 'WAITING_FOR_DOUBLE_RESPONSE'
        ? 'CPU deciding double…'
        : 'CPU thinking…';
    }
    switch (game.status) {
      case 'WAITING_FOR_ROLL':
        return 'Roll dice';
      case 'WAITING_FOR_MOVE':
        return 'Make your move';
      case 'WAITING_FOR_CONFIRM':
        return 'Confirm or undo';
      case 'WAITING_FOR_DOUBLE_RESPONSE':
        return 'Respond to double';
      case 'GAME_OVER':
        return 'Game complete';
      case 'FINISHED':
        return 'Match complete';
    }
  })();

  const scoreMeta = `${game.matchLength === 1 ? '1-Pt' : `To ${game.matchLength} · G${game.gameNumber}`}${
    game.crawfordGame ? ' · CR' : ''
  }`;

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
        <span className="status-text">{statusText}</span>
      </div>

      <div className="match-scoreboard" aria-label="Match scoreboard">
        <span
          className="score-meta"
          title={game.crawfordGame ? 'Crawford game' : undefined}
        >
          {scoreMeta}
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
        {onOpenStudyReport ? (
          <button
            type="button"
            className={`btn ${
              game.status === 'FINISHED' || game.status === 'GAME_OVER' ? 'btn-primary' : ''
            }`}
            onClick={onOpenStudyReport}
            disabled={loading || !canStudyReport}
            title="Generate a Post-Match Study Report powered by GNU Backgammon & Gemini"
          >
            Study Report
          </button>
        ) : null}
        <button
          type="button"
          className="btn"
          onClick={onOpenResign}
          disabled={loading || isCpuTurn || (game.resignOptions ?? []).length === 0}
        >
          Resign
        </button>
        <button type="button" className="btn" onClick={onReset} disabled={loading}>
          Reset
        </button>
        <button type="button" className="btn" onClick={onNewGame} disabled={loading}>
          New Match
        </button>
      </div>
    </div>
  );
};
