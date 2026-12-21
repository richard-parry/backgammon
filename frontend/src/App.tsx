import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  ApiError,
  confirmTurn,
  createGame,
  executeCpuStep,
  getGame,
  makeMove,
  makeMoveBatch,
  offerDouble,
  reportClientError,
  resetGame,
  respondToDouble,
  rollDice,
  startNextGame,
  undoMove,
  updateGameSettings,
} from './api/gameApi';
import { Board } from './components/Board';
import { Controls } from './components/Controls';
import { OptionsMenu } from './components/OptionsMenu';
import {
  BEAR_OFF_POINT,
  CpuLevel,
  GameMode,
  GameState,
  MatchLength,
} from './types/game';
import { playSoundEffect } from './utils/soundEffects';
import './App.css';

const SOUND_STORAGE_KEY = 'backgammon.soundEnabled';
const MODE_STORAGE_KEY = 'backgammon.gameMode';
const CPU_LEVEL_STORAGE_KEY = 'backgammon.cpuLevel';
const MATCH_LENGTH_STORAGE_KEY = 'backgammon.matchLength';

function readStoredGameMode(): GameMode {
  try {
    const saved = window.localStorage.getItem(MODE_STORAGE_KEY);
    return saved === 'ONE_PLAYER' ? 'ONE_PLAYER' : 'TWO_PLAYER';
  } catch {
    return 'TWO_PLAYER';
  }
}

function readStoredCpuLevel(): CpuLevel {
  try {
    const saved = window.localStorage.getItem(CPU_LEVEL_STORAGE_KEY);
    if (
      saved === 'BEGINNER' ||
      saved === 'INTERMEDIATE' ||
      saved === 'ADVANCED' ||
      saved === 'EXPERT'
    ) {
      return saved;
    }
    return 'INTERMEDIATE';
  } catch {
    return 'INTERMEDIATE';
  }
}

function readStoredMatchLength(): MatchLength {
  try {
    const saved = Number(window.localStorage.getItem(MATCH_LENGTH_STORAGE_KEY));
    if (saved === 1 || saved === 3 || saved === 5 || saved === 7) {
      return saved;
    }
    return 3;
  } catch {
    return 3;
  }
}

function playMoveSound(
  prevGame: GameState,
  updated: GameState,
  targetPoint: number | null,
  soundEnabled: boolean,
) {
  const isBearOff =
    targetPoint === BEAR_OFF_POINT ||
    updated.whiteBorneOff > prevGame.whiteBorneOff ||
    updated.blackBorneOff > prevGame.blackBorneOff;
  const isHit =
    updated.whiteBar > prevGame.whiteBar ||
    updated.blackBar > prevGame.blackBar;

  if (isBearOff) {
    playSoundEffect('bearOff', soundEnabled);
  } else if (isHit) {
    playSoundEffect('hit', soundEnabled);
  } else {
    playSoundEffect('move', soundEnabled);
  }
}

export const App: React.FC = () => {
  const [game, setGame] = useState<GameState | null>(null);
  const [selectedFrom, setSelectedFrom] = useState<number | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [rollAnimKey, setRollAnimKey] = useState(0);
  const [cpuRetryNonce, setCpuRetryNonce] = useState(0);
  const [soundEnabled, setSoundEnabled] = useState<boolean>(() => {
    try {
      const saved = window.localStorage.getItem(SOUND_STORAGE_KEY);
      return saved === null ? true : saved === 'true';
    } catch {
      return true;
    }
  });
  const [gameMode, setGameMode] = useState<GameMode>(readStoredGameMode);
  const [cpuLevel, setCpuLevel] = useState<CpuLevel>(readStoredCpuLevel);
  const [matchLength, setMatchLength] = useState<MatchLength>(readStoredMatchLength);

  const didInitRef = useRef(false);
  const cpuAutoRetryCountRef = useRef(0);

  const soundEnabledRef = useRef(soundEnabled);
  useEffect(() => {
    soundEnabledRef.current = soundEnabled;
  }, [soundEnabled]);

  const gameModeRef = useRef(gameMode);
  useEffect(() => {
    gameModeRef.current = gameMode;
  }, [gameMode]);

  const cpuLevelRef = useRef(cpuLevel);
  useEffect(() => {
    cpuLevelRef.current = cpuLevel;
  }, [cpuLevel]);

  const matchLengthRef = useRef(matchLength);
  useEffect(() => {
    matchLengthRef.current = matchLength;
  }, [matchLength]);

  const gameRef = useRef(game);
  useEffect(() => {
    gameRef.current = game;
  }, [game]);

  // Report uncaught browser errors and unhandled promise rejections
  useEffect(() => {
    const handleWindowError = (event: ErrorEvent) => {
      const activeGame = gameRef.current;
      void reportClientError({
        gameId: activeGame?.id,
        action: 'window.error',
        errorName: event.error instanceof Error ? event.error.name : 'ErrorEvent',
        errorMessage: event.message || 'Unknown window error',
        stack: event.error instanceof Error ? event.error.stack : `${event.filename}:${event.lineno}:${event.colno}`,
        gameStatus: activeGame?.status,
        currentTurn: activeGame?.currentTurn,
      });
    };

    const handleUnhandledRejection = (event: PromiseRejectionEvent) => {
      const activeGame = gameRef.current;
      const reason = event.reason;
      void reportClientError({
        gameId: activeGame?.id,
        action: 'window.unhandledrejection',
        errorName: reason instanceof Error ? reason.name : 'UnhandledRejection',
        errorMessage: reason instanceof Error ? reason.message : String(reason),
        stack: reason instanceof Error ? reason.stack : undefined,
        gameStatus: activeGame?.status,
        currentTurn: activeGame?.currentTurn,
      });
    };

    window.addEventListener('error', handleWindowError);
    window.addEventListener('unhandledrejection', handleUnhandledRejection);
    return () => {
      window.removeEventListener('error', handleWindowError);
      window.removeEventListener('unhandledrejection', handleUnhandledRejection);
    };
  }, []);

  const handleToggleSound = () => {
    setSoundEnabled((prev) => {
      const next = !prev;
      try {
        window.localStorage.setItem(SOUND_STORAGE_KEY, String(next));
      } catch {
        // ignore storage errors
      }
      return next;
    });
  };

  const handleChangeGameMode = async (nextMode: GameMode) => {
    setGameMode(nextMode);
    try {
      window.localStorage.setItem(MODE_STORAGE_KEY, nextMode);
    } catch {
      // ignore storage errors
    }

    if (!game) return;
    setLoading(true);
    setError(null);
    setSelectedFrom(null);
    cpuAutoRetryCountRef.current = 0;
    try {
      const updated = await updateGameSettings(
        game.id,
        {
          gameMode: nextMode,
          cpuLevel,
          matchLength,
        },
        game,
      );
      setGame(updated);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to update player mode');
    } finally {
      setLoading(false);
    }
  };

  const handleChangeCpuLevel = async (nextLevel: CpuLevel) => {
    setCpuLevel(nextLevel);
    try {
      window.localStorage.setItem(CPU_LEVEL_STORAGE_KEY, nextLevel);
    } catch {
      // ignore storage errors
    }

    if (!game) return;
    setLoading(true);
    setError(null);
    cpuAutoRetryCountRef.current = 0;
    try {
      const updated = await updateGameSettings(
        game.id,
        {
          gameMode,
          cpuLevel: nextLevel,
          matchLength,
        },
        game,
      );
      setGame(updated);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to update CPU level');
    } finally {
      setLoading(false);
    }
  };

  const handleChangeMatchLength = async (nextLength: MatchLength) => {
    setMatchLength(nextLength);
    try {
      window.localStorage.setItem(MATCH_LENGTH_STORAGE_KEY, String(nextLength));
    } catch {
      // ignore storage errors
    }

    if (!game) return;
    setLoading(true);
    setError(null);
    setSelectedFrom(null);
    cpuAutoRetryCountRef.current = 0;
    try {
      const updated = await updateGameSettings(
        game.id,
        {
          gameMode,
          cpuLevel,
          matchLength: nextLength,
        },
        game,
      );
      setGame(updated);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to update game length');
    } finally {
      setLoading(false);
    }
  };

  const startNewGame = useCallback(async () => {
    setLoading(true);
    setError(null);
    setSelectedFrom(null);
    setRollAnimKey(0);
    cpuAutoRetryCountRef.current = 0;
    try {
      const state = await createGame({
        gameMode: gameModeRef.current,
        cpuLevel: cpuLevelRef.current,
        matchLength: matchLengthRef.current,
      });
      setGame(state);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to create game');
    } finally {
      setLoading(false);
    }
  }, []);

  // Guard initial creation so React StrictMode doesn't create duplicate orphan match logs
  useEffect(() => {
    if (didInitRef.current) {
      return;
    }
    didInitRef.current = true;
    void startNewGame();
  }, [startNewGame]);

  const isCpuTurn =
    game !== null &&
    game.gameMode === 'ONE_PLAYER' &&
    ((game.currentTurn === 'BLACK' &&
      (game.status === 'WAITING_FOR_ROLL' ||
        game.status === 'WAITING_FOR_MOVE' ||
        game.status === 'WAITING_FOR_CONFIRM')) ||
      (game.status === 'WAITING_FOR_DOUBLE_RESPONSE' &&
        game.doubleOfferedBy === 'WHITE'));

  // Automatic step-by-step CPU playback in 1-player mode with auto-sync retry
  useEffect(() => {
    if (!game || !isCpuTurn) {
      return;
    }

    let cancelled = false;
    let retryTimer: number | undefined;
    const prevGame = game;
    const delayMs =
      prevGame.status === 'WAITING_FOR_ROLL' ||
      prevGame.status === 'WAITING_FOR_DOUBLE_RESPONSE'
        ? 550
        : 600;

    const timer = window.setTimeout(async () => {
      try {
        const updated = await executeCpuStep(prevGame.id, {
          gameStatus: prevGame.status,
          currentTurn: prevGame.currentTurn,
          prevState: prevGame,
        });
        if (cancelled) return;
        cpuAutoRetryCountRef.current = 0;
        setError(null);
        setGame(updated);
        setSelectedFrom(null);

        if (
          prevGame.status === 'WAITING_FOR_ROLL' &&
          updated.status !== 'WAITING_FOR_DOUBLE_RESPONSE'
        ) {
          setRollAnimKey((k) => k + 1);
          playSoundEffect('diceRoll', soundEnabledRef.current);
        } else if (prevGame.status === 'WAITING_FOR_MOVE') {
          playMoveSound(prevGame, updated, null, soundEnabledRef.current);
        }
      } catch (err) {
        if (cancelled) return;

        // If we haven't retried yet, wait briefly, sync with server, and retry once automatically
        if (cpuAutoRetryCountRef.current < 1) {
          cpuAutoRetryCountRef.current += 1;
          retryTimer = window.setTimeout(async () => {
            if (cancelled) return;
            try {
              const synced = await getGame(prevGame.id);
              if (cancelled) return;
              setGame(synced);
            } catch {
              // Fall through and let retry nonce attempt or surface error
            }
            if (!cancelled) {
              setCpuRetryNonce((n) => n + 1);
            }
          }, 1200);
          return;
        }

        const msg =
          err instanceof ApiError
            ? `CPU request failed (${err.status ?? 'network'}): ${err.message}`
            : err instanceof Error
              ? err.message
              : 'CPU move failed';
        setError(msg);
      }
    }, delayMs);

    return () => {
      cancelled = true;
      window.clearTimeout(timer);
      if (retryTimer !== undefined) {
        window.clearTimeout(retryTimer);
      }
    };
  }, [game, isCpuTurn, cpuRetryNonce]);

  const handleRecoverFromError = async () => {
    if (!game) {
      await startNewGame();
      return;
    }
    setLoading(true);
    setError(null);
    setSelectedFrom(null);
    cpuAutoRetryCountRef.current = 0;
    try {
      const synced = await getGame(game.id);
      setGame(synced);
      setCpuRetryNonce((n) => n + 1);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to sync with backend');
    } finally {
      setLoading(false);
    }
  };

  const handleRoll = async () => {
    if (!game || isCpuTurn || game.status !== 'WAITING_FOR_ROLL') return;
    setLoading(true);
    setError(null);
    setSelectedFrom(null);
    try {
      const state = await rollDice(game.id, game);
      setGame(state);
      setRollAnimKey((k) => k + 1);
      playSoundEffect('diceRoll', soundEnabled);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to roll dice');
    } finally {
      setLoading(false);
    }
  };

  const handleOfferDouble = async () => {
    if (!game || isCpuTurn || !game.canDouble) return;
    setLoading(true);
    setError(null);
    setSelectedFrom(null);
    try {
      const state = await offerDouble(game.id, game);
      setGame(state);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to offer double');
    } finally {
      setLoading(false);
    }
  };

  const handleRespondDouble = async (accept: boolean) => {
    if (!game || isCpuTurn || game.status !== 'WAITING_FOR_DOUBLE_RESPONSE') return;
    setLoading(true);
    setError(null);
    setSelectedFrom(null);
    try {
      const state = await respondToDouble(game.id, accept, game);
      setGame(state);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to respond to double');
    } finally {
      setLoading(false);
    }
  };

  const handleNextGame = async () => {
    if (!game || game.status !== 'GAME_OVER') return;
    setLoading(true);
    setError(null);
    setSelectedFrom(null);
    setRollAnimKey(0);
    cpuAutoRetryCountRef.current = 0;
    try {
      const state = await startNextGame(game.id, game);
      setGame(state);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to start next game');
    } finally {
      setLoading(false);
    }
  };

  const handleReset = async () => {
    if (!game) return;
    setLoading(true);
    setError(null);
    setSelectedFrom(null);
    setRollAnimKey(0);
    cpuAutoRetryCountRef.current = 0;
    try {
      const state = await resetGame(game.id, game);
      setGame(state);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to reset game');
    } finally {
      setLoading(false);
    }
  };

  const handleUndo = async () => {
    if (!game || loading || isCpuTurn || !game.canUndo) return;
    setLoading(true);
    setError(null);
    setSelectedFrom(null);
    try {
      const updated = await undoMove(game.id, game);
      setGame(updated);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to undo move');
    } finally {
      setLoading(false);
    }
  };

  const handleConfirm = async () => {
    if (!game || loading || isCpuTurn || !game.canConfirm) return;
    setLoading(true);
    setError(null);
    setSelectedFrom(null);
    try {
      const updated = await confirmTurn(game.id, game);
      setGame(updated);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to confirm turn');
    } finally {
      setLoading(false);
    }
  };

  const handleSelectPoint = async (point: number) => {
    if (!game || loading || isCpuTurn || game.status !== 'WAITING_FOR_MOVE') {
      return;
    }

    const ownPoint =
      point >= 0 && point < 24
        ? game.currentTurn === 'WHITE'
          ? game.points[point] > 0
          : game.points[point] < 0
        : false;
    const canMoveFromPoint = game.legalMoves.some((m) => m.fromPoint === point);
    const pointMake =
      point >= 0 && point < 24
        ? (game.pointMakeOptions ?? []).find((opt) => opt.targetPoint === point)
        : undefined;

    if (selectedFrom !== null) {
      const matchingMove = game.legalMoves.find(
        (m) => m.fromPoint === selectedFrom && m.toPoint === point,
      );
      if (matchingMove) {
        setLoading(true);
        setError(null);
        try {
          const prevGame = game;
          const updated = await makeMove(
            game.id,
            {
              fromPoint: selectedFrom,
              toPoint: point,
            },
            prevGame,
          );
          setGame(updated);
          setSelectedFrom(null);
          playMoveSound(prevGame, updated, point, soundEnabled);
        } catch (err) {
          setError(err instanceof Error ? err.message : 'Move failed');
        } finally {
          setLoading(false);
        }
        return;
      }

      if (selectedFrom === point) {
        setSelectedFrom(null);
        return;
      }
    }

    // One-click move of 2 checkers to make an open/opponent point
    if (pointMake && (!ownPoint || !canMoveFromPoint)) {
      setLoading(true);
      setError(null);
      try {
        const prevGame = game;
        const batchMoves = pointMake.moves.map((m) => ({
          fromPoint: m.fromPoint,
          toPoint: m.toPoint,
        }));
        const updated = await makeMoveBatch(game.id, batchMoves, prevGame);
        setGame(updated);
        setSelectedFrom(null);
        playMoveSound(prevGame, updated, point, soundEnabled);
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Move failed');
      } finally {
        setLoading(false);
      }
      return;
    }

    if (canMoveFromPoint) {
      setSelectedFrom(point);
    } else {
      setSelectedFrom(null);
    }
  };

  const canRoll = game !== null && !loading && !isCpuTurn && game.status === 'WAITING_FOR_ROLL';
  const canDouble = game !== null && !loading && !isCpuTurn && game.canDouble;
  const showDoubleResponse =
    game !== null && !loading && !isCpuTurn && game.status === 'WAITING_FOR_DOUBLE_RESPONSE';

  return (
    <div className="app">
      <header className="app-header">
        <h1>Backgammon</h1>
        <div className="header-actions">
          <div className="segmented-control header-mode-toggle" role="group" aria-label="Player mode">
            <button
              type="button"
              className={`segmented-btn ${gameMode === 'ONE_PLAYER' ? 'segmented-btn-active' : ''}`}
              onClick={() => handleChangeGameMode('ONE_PLAYER')}
              disabled={loading}
              aria-pressed={gameMode === 'ONE_PLAYER'}
            >
              1 Player
            </button>
            <button
              type="button"
              className={`segmented-btn ${gameMode === 'TWO_PLAYER' ? 'segmented-btn-active' : ''}`}
              onClick={() => handleChangeGameMode('TWO_PLAYER')}
              disabled={loading}
              aria-pressed={gameMode === 'TWO_PLAYER'}
            >
              2 Players
            </button>
          </div>
          {game ? <span className="game-id">Game ID: {game.id.slice(0, 8)}</span> : null}
          <OptionsMenu
            soundEnabled={soundEnabled}
            onToggleSound={handleToggleSound}
            gameMode={gameMode}
            onChangeGameMode={handleChangeGameMode}
            cpuLevel={cpuLevel}
            onChangeCpuLevel={handleChangeCpuLevel}
            matchLength={matchLength}
            onChangeMatchLength={handleChangeMatchLength}
            disabled={loading}
          />
        </div>
      </header>

      {error ? (
        <div className="error-banner" role="alert">
          <span className="error-banner-text">{error}</span>
          <div className="error-banner-actions">
            <button
              type="button"
              className="btn error-action-btn"
              onClick={handleRecoverFromError}
              disabled={loading}
            >
              Retry / Sync
            </button>
            <button
              type="button"
              className="btn error-action-btn"
              onClick={() => setError(null)}
            >
              Dismiss
            </button>
          </div>
        </div>
      ) : null}

      {game ? (
        <>
          <Controls
            game={game}
            loading={loading}
            isCpuTurn={isCpuTurn}
            onReset={handleReset}
            onNewGame={startNewGame}
            onNextGame={handleNextGame}
          />
          <Board
            game={game}
            selectedFrom={selectedFrom}
            onSelectPoint={handleSelectPoint}
            disabled={isCpuTurn || loading}
            rollAnimKey={rollAnimKey}
            canRoll={canRoll}
            onRoll={handleRoll}
            canDouble={canDouble}
            onDouble={handleOfferDouble}
            showDoubleResponse={showDoubleResponse}
            onRespondDouble={handleRespondDouble}
            onUndo={handleUndo}
            onConfirm={handleConfirm}
            isCpuTurn={isCpuTurn}
            loading={loading}
          />
        </>
      ) : (
        <div className="loading-box">Connecting to Backgammon backend...</div>
      )}
    </div>
  );
};

export default App;
