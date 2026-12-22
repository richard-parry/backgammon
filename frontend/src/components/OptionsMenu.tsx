import React, { useEffect, useRef, useState } from 'react';
import {
  BLUNDER_THRESHOLD_OPTIONS,
  BOARD_THEMES,
  BlunderThresholdPreset,
  BoardThemeId,
  CPU_LEVEL_OPTIONS,
  CoachingMode,
  CpuLevel,
  GameMode,
  MATCH_LENGTH_OPTIONS,
  MatchLength,
} from '../types/game';

interface OptionsMenuProps {
  soundEnabled: boolean;
  onToggleSound: () => void;
  boardTheme: BoardThemeId;
  onChangeBoardTheme: (themeId: BoardThemeId) => void;
  coachingMode: CoachingMode;
  onChangeCoachingMode: (mode: CoachingMode) => void;
  blunderThreshold: BlunderThresholdPreset;
  onChangeBlunderThreshold: (threshold: BlunderThresholdPreset) => void;
  gameMode: GameMode;
  onChangeGameMode: (mode: GameMode) => void;
  cpuLevel: CpuLevel;
  onChangeCpuLevel: (level: CpuLevel) => void;
  matchLength: MatchLength;
  activeMatchLength: MatchLength;
  matchStarted: boolean;
  onChangeMatchLength: (length: MatchLength) => void;
  onExportMat?: () => void;
  onOpenStudyReport?: () => void;
  disabled?: boolean;
}

export const OptionsMenu: React.FC<OptionsMenuProps> = ({
  soundEnabled,
  onToggleSound,
  boardTheme,
  onChangeBoardTheme,
  coachingMode,
  onChangeCoachingMode,
  blunderThreshold,
  onChangeBlunderThreshold,
  gameMode,
  onChangeGameMode,
  cpuLevel,
  onChangeCpuLevel,
  matchLength,
  activeMatchLength,
  matchStarted,
  onChangeMatchLength,
  onExportMat,
  onOpenStudyReport,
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
            <div className="option-header-inline">
              <span className="option-title">Default Match Length</span>
              {matchStarted ? (
                <span className="option-badge">
                  Active locked: {activeMatchLength === 1 ? '1 pt' : `${activeMatchLength} pts`}
                </span>
              ) : null}
            </div>
            <div className="match-length-grid" role="group" aria-label="Default match length">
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
              {matchStarted
                ? 'Default for new matches. Active match length cannot be changed once started.'
                : 'Default points to win when starting a new match (cube active for 3, 5, 7).'}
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

          <div className="option-block">
            <span className="option-title">Board Colour</span>
            <div className="board-theme-grid" role="group" aria-label="Board colour">
              {BOARD_THEMES.map((theme) => (
                <button
                  key={theme.id}
                  type="button"
                  className={`theme-swatch-btn ${boardTheme === theme.id ? 'theme-swatch-active' : ''}`}
                  onClick={() => onChangeBoardTheme(theme.id)}
                  aria-pressed={boardTheme === theme.id}
                  title={theme.name}
                >
                  <span
                    className="theme-swatch-preview"
                    style={{
                      backgroundColor: theme.felt,
                      borderColor: theme.frame,
                    }}
                    aria-hidden="true"
                  >
                    <span
                      className="swatch-point swatch-point-dark"
                      style={{ backgroundColor: theme.pointDark }}
                    />
                    <span
                      className="swatch-point swatch-point-light"
                      style={{ backgroundColor: theme.pointLight }}
                    />
                  </span>
                  <span className="theme-swatch-name">{theme.name}</span>
                </button>
              ))}
            </div>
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

          <div className="options-divider" />

          <div className="option-block">
            <span className="option-title">Coaching Mode</span>
            <div className="segmented-control" role="group" aria-label="Coaching mode">
              {([
                ['OFF', 'Off'],
                ['ANALYSIS', 'Analysis'],
                ['TRAINING', 'Training'],
              ] as [CoachingMode, string][]).map(([mode, label]) => (
                <button
                  key={mode}
                  type="button"
                  className={`segmented-btn ${coachingMode === mode ? 'segmented-btn-active' : ''}`}
                  onClick={() => onChangeCoachingMode(mode)}
                  aria-pressed={coachingMode === mode}
                >
                  {label}
                </button>
              ))}
            </div>
            <span className="option-description">
              {coachingMode === 'TRAINING'
                ? 'Training — offers hints on what to think about before you play, with an optional toggle to reveal the suggested move.'
                : coachingMode === 'ANALYSIS'
                  ? 'Analysis — checks confirmed moves for mistakes with redo option.'
                  : 'Off — play continuously without coaching or move checks.'}
            </span>
          </div>

          {coachingMode !== 'OFF' ? (
            <div className="option-block" style={{ marginTop: '0.65rem' }}>
              <span className="option-title">Blunder Sensitivity</span>
              <div className="segmented-control" role="group" aria-label="Blunder sensitivity">
                {BLUNDER_THRESHOLD_OPTIONS.map((opt) => (
                  <button
                    key={opt.value}
                    type="button"
                    className={`segmented-btn ${blunderThreshold === opt.value ? 'segmented-btn-active' : ''}`}
                    onClick={() => onChangeBlunderThreshold(opt.value)}
                    aria-pressed={blunderThreshold === opt.value}
                  >
                    {opt.label}
                  </button>
                ))}
              </div>
            </div>
          ) : null}

          {onExportMat || onOpenStudyReport ? (
            <>
              <div className="options-divider" />
              <div className="option-block">
                <span className="option-title">Match Export &amp; Study</span>
                {onOpenStudyReport ? (
                  <button
                    type="button"
                    className="btn btn-primary"
                    onClick={() => {
                      onOpenStudyReport();
                      setOpen(false);
                    }}
                    disabled={disabled}
                  >
                    Post-Match Study Report
                  </button>
                ) : null}
                {onExportMat ? (
                  <button
                    type="button"
                    className="btn"
                    onClick={() => {
                      onExportMat();
                      setOpen(false);
                    }}
                    disabled={disabled}
                  >
                    Export Jellyfish .mat
                  </button>
                ) : null}
                <span className="option-description">
                  Generate a Gemini AI study report or download the Jellyfish .mat transcript.
                </span>
              </div>
            </>
          ) : null}
        </div>
      ) : null}
    </div>
  );
};
