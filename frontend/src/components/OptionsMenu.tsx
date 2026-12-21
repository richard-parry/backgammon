import React, { useEffect, useRef, useState } from 'react';
import {
  CPU_LEVEL_OPTIONS,
  CpuLevel,
  GameMode,
  MATCH_LENGTH_OPTIONS,
  MatchLength,
} from '../types/game';

interface OptionsMenuProps {
  soundEnabled: boolean;
  onToggleSound: () => void;
  gameMode: GameMode;
  onChangeGameMode: (mode: GameMode) => void;
  cpuLevel: CpuLevel;
  onChangeCpuLevel: (level: CpuLevel) => void;
  matchLength: MatchLength;
  onChangeMatchLength: (length: MatchLength) => void;
  disabled?: boolean;
}

export const OptionsMenu: React.FC<OptionsMenuProps> = ({
  soundEnabled,
  onToggleSound,
  gameMode,
  onChangeGameMode,
  cpuLevel,
  onChangeCpuLevel,
  matchLength,
  onChangeMatchLength,
  disabled = false,
}) => {
  const [open, setOpen] = useState(false);
  const menuRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    if (!open) return;

    const handleClickOutside = (event: MouseEvent) => {
      if (menuRef.current && !menuRef.current.contains(event.target as Node)) {
        setOpen(false);
      }
    };

    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        setOpen(false);
      }
    };

    document.addEventListener('mousedown', handleClickOutside);
    document.addEventListener('keydown', handleKeyDown);
    return () => {
      document.removeEventListener('mousedown', handleClickOutside);
      document.removeEventListener('keydown', handleKeyDown);
    };
  }, [open]);

  const selectedLevelOption =
    CPU_LEVEL_OPTIONS.find((opt) => opt.value === cpuLevel) ?? CPU_LEVEL_OPTIONS[1];

  return (
    <div className="options-menu" ref={menuRef}>
      <button
        type="button"
        className="btn options-trigger"
        onClick={() => setOpen((prev) => !prev)}
        aria-expanded={open}
        aria-haspopup="menu"
      >
        Options
      </button>

      {open ? (
        <div className="options-dropdown" role="menu">
          <div className="options-heading">Options</div>

          <div className="option-block">
            <span className="option-title">Players</span>
            <div className="segmented-control" role="group" aria-label="Player mode">
              <button
                type="button"
                className={`segmented-btn ${gameMode === 'ONE_PLAYER' ? 'segmented-btn-active' : ''}`}
                onClick={() => onChangeGameMode('ONE_PLAYER')}
                disabled={disabled}
                aria-pressed={gameMode === 'ONE_PLAYER'}
              >
                1 Player
              </button>
              <button
                type="button"
                className={`segmented-btn ${gameMode === 'TWO_PLAYER' ? 'segmented-btn-active' : ''}`}
                onClick={() => onChangeGameMode('TWO_PLAYER')}
                disabled={disabled}
                aria-pressed={gameMode === 'TWO_PLAYER'}
              >
                2 Players
              </button>
            </div>
            <span className="option-description">
              {gameMode === 'ONE_PLAYER'
                ? 'You play White; CPU plays Black.'
                : 'Local pass-and-play for two players.'}
            </span>
          </div>

          <div className="options-divider" />

          <div className="option-block">
            <span className="option-title">Game Length</span>
            <div className="match-length-grid" role="group" aria-label="Game length">
              {MATCH_LENGTH_OPTIONS.map((length) => (
                <button
                  key={length}
                  type="button"
                  className={`level-btn ${matchLength === length ? 'level-btn-active' : ''}`}
                  onClick={() => onChangeMatchLength(length)}
                  disabled={disabled}
                  aria-pressed={matchLength === length}
                >
                  {length === 1 ? '1 pt' : `${length} pts`}
                </button>
              ))}
            </div>
            <span className="option-description">
              Points to win the match (doubling cube active for 3, 5, 7).
            </span>
          </div>

          <div className="options-divider" />

          <div className={`option-block ${gameMode === 'TWO_PLAYER' ? 'option-muted' : ''}`}>
            <div className="option-header-inline">
              <span className="option-title">CPU Level</span>
              {gameMode === 'TWO_PLAYER' ? (
                <span className="option-badge">Active in 1 Player mode</span>
              ) : null}
            </div>
            <div className="cpu-level-grid" role="group" aria-label="CPU difficulty level">
              {CPU_LEVEL_OPTIONS.map((option) => (
                <button
                  key={option.value}
                  type="button"
                  className={`level-btn ${cpuLevel === option.value ? 'level-btn-active' : ''}`}
                  onClick={() => onChangeCpuLevel(option.value)}
                  disabled={disabled}
                  aria-pressed={cpuLevel === option.value}
                >
                  {option.label}
                </button>
              ))}
            </div>
            <span className="option-description">{selectedLevelOption.description}</span>
          </div>

          <div className="options-divider" />

          <label className="option-row">
            <div className="option-text">
              <span className="option-title">Sound Effects</span>
              <span className="option-description">
                Dice roll, movement, hits &amp; bearing off
              </span>
            </div>
            <button
              type="button"
              role="switch"
              aria-checked={soundEnabled}
              aria-label="Toggle sound effects"
              className={`toggle-switch ${soundEnabled ? 'toggle-on' : ''}`}
              onClick={onToggleSound}
            >
              <span className="toggle-thumb" />
            </button>
          </label>
        </div>
      ) : null}
    </div>
  );
};
