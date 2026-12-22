import React, { useEffect, useState } from 'react';
import {
  CPU_LEVEL_OPTIONS,
  CpuLevel,
  CreateGameRequest,
  GameMode,
  MATCH_LENGTH_OPTIONS,
  MatchLength,
} from '../types/game';

interface NewMatchModalProps {
  open: boolean;
  initialGameMode: GameMode;
  initialCpuLevel: CpuLevel;
  defaultMatchLength: MatchLength;
  loading?: boolean;
  onCancel: () => void;
  onStartMatch: (config: CreateGameRequest & { matchLength: MatchLength }) => void;
}

export const NewMatchModal: React.FC<NewMatchModalProps> = ({
  open,
  initialGameMode,
  initialCpuLevel,
  defaultMatchLength,
  loading = false,
  onCancel,
  onStartMatch,
}) => {
  const [gameMode, setGameMode] = useState<GameMode>(initialGameMode);
  const [cpuLevel, setCpuLevel] = useState<CpuLevel>(initialCpuLevel);
  const [matchLength, setMatchLength] = useState<MatchLength>(defaultMatchLength);

  useEffect(() => {
    if (!open) return;
    setGameMode(initialGameMode);
    setCpuLevel(initialCpuLevel);
    setMatchLength(defaultMatchLength);
  }, [open, initialGameMode, initialCpuLevel, defaultMatchLength]);

  useEffect(() => {
    if (!open) return;
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape' && !loading) {
        onCancel();
      }
    };
    document.addEventListener('keydown', handleKeyDown);
    return () => document.removeEventListener('keydown', handleKeyDown);
  }, [open, loading, onCancel]);

  if (!open) {
    return null;
  }

  const selectedLevelOption =
    CPU_LEVEL_OPTIONS.find((opt) => opt.value === cpuLevel) ?? CPU_LEVEL_OPTIONS[1];

  const handleSubmit = (event: React.FormEvent) => {
    event.preventDefault();
    onStartMatch({ gameMode, cpuLevel, matchLength });
  };

  return (
    <div
      className="modal-backdrop"
      role="dialog"
      aria-modal="true"
      aria-labelledby="new-match-modal-title"
      onClick={(e) => {
        if (e.target === e.currentTarget && !loading) {
          onCancel();
        }
      }}
    >
      <form className="modal-card" onSubmit={handleSubmit}>
        <div className="modal-header">
          <h2 id="new-match-modal-title">Start New Match</h2>
          <p className="modal-subtitle">
            Choose players, match level, and match length. Match length is locked once play starts.
          </p>
        </div>

        <div className="option-block">
          <span className="option-title">Players</span>
          <div className="segmented-control" role="group" aria-label="New match player mode">
            <button
              type="button"
              className={`segmented-btn ${gameMode === 'ONE_PLAYER' ? 'segmented-btn-active' : ''}`}
              onClick={() => setGameMode('ONE_PLAYER')}
              aria-pressed={gameMode === 'ONE_PLAYER'}
            >
              1 Player
            </button>
            <button
              type="button"
              className={`segmented-btn ${gameMode === 'TWO_PLAYER' ? 'segmented-btn-active' : ''}`}
              onClick={() => setGameMode('TWO_PLAYER')}
              aria-pressed={gameMode === 'TWO_PLAYER'}
            >
              2 Players
            </button>
          </div>
        </div>

        <div className="option-block">
          <span className="option-title">Match Length</span>
          <div className="match-length-grid" role="group" aria-label="New match length">
            {MATCH_LENGTH_OPTIONS.map((length) => (
              <button
                key={length}
                type="button"
                className={`level-btn ${matchLength === length ? 'level-btn-active' : ''}`}
                onClick={() => setMatchLength(length)}
                aria-pressed={matchLength === length}
              >
                {length === 1 ? '1 pt' : `${length} pts`}
              </button>
            ))}
          </div>
          <span className="option-description">
            Default from Options: {defaultMatchLength === 1 ? '1 pt' : `${defaultMatchLength} pts`}.
          </span>
        </div>

        <div className={`option-block ${gameMode === 'TWO_PLAYER' ? 'option-muted' : ''}`}>
          <div className="option-header-inline">
            <span className="option-title">Match Level (CPU Difficulty)</span>
            {gameMode === 'TWO_PLAYER' ? (
              <span className="option-badge">1 Player mode</span>
            ) : null}
          </div>
          <div className="cpu-level-grid" role="group" aria-label="New match CPU level">
            {CPU_LEVEL_OPTIONS.map((option) => (
              <button
                key={option.value}
                type="button"
                className={`level-btn ${cpuLevel === option.value ? 'level-btn-active' : ''}`}
                onClick={() => setCpuLevel(option.value)}
                aria-pressed={cpuLevel === option.value}
              >
                {option.label}
              </button>
            ))}
          </div>
          <span className="option-description">{selectedLevelOption.description}</span>
        </div>

        <div className="modal-actions">
          <button type="button" className="btn" onClick={onCancel} disabled={loading}>
            Cancel
          </button>
          <button type="submit" className="btn btn-primary" disabled={loading}>
            Start Match
          </button>
        </div>
      </form>
    </div>
  );
};
