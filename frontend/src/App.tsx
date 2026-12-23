import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  clearStoredAuthToken,
  fetchCurrentUser,
  getStoredAuthToken,
  logoutUser,
  setUnauthorizedHandler,
} from './api/authApi';
import {
  ApiError,
  analyzeLastTurn,
  askStudyReportFollowUp,
  confirmTurn,
  createGame,
  executeCpuStep,
  exportMatchMat,
  generateStudyReport,
  getGame,
  makeMove,
  makeMoveBatch,
  offerDouble,
  redoLastTurn,
  reportClientError,
  resetGame,
  resignGame,
  respondToDouble,
  rollDice,
  startNextGame,
  suggestDoubleResponse,
  suggestMove,
  undoMove,
  updateGameSettings,
} from './api/gameApi';
import { AnalysisPanel, AnalysisSessionStats } from './components/AnalysisPanel';
import { AuthScreen } from './components/AuthScreen';
import { Board } from './components/Board';
import { Controls } from './components/Controls';
import { MatchHistoryPage } from './components/MatchHistoryPage';
import { MatchStudyReportModal } from './components/MatchStudyReportModal';
import { NewMatchModal } from './components/NewMatchModal';
import { OptionsMenu } from './components/OptionsMenu';
import { ResignModal } from './components/ResignModal';
import { AuthResponse, AuthUser } from './types/auth';
import {
  BEAR_OFF_POINT,
  BOARD_THEMES,
  BlunderThresholdPreset,
  BoardPreview,
  BoardPreviewMode,
  BoardThemeId,
  CoachingMode,
  CpuLevel,
  CreateGameRequest,
  DoubleSuggestionResponse,
  GameMode,
  GameState,
  GeminiModelId,
  KeyMoment,
  MatchLength,
  MatchStudyReportResponse,
  MoveAnalysisResponse,
  MoveSuggestionResponse,
  Player,
  StudyChatMessage,
  StudyScopePreset,
} from './types/game';
import { playSoundEffect } from './utils/soundEffects';
import './App.css';

const SOUND_STORAGE_KEY = 'backgammon.soundEnabled';
const MODE_STORAGE_KEY = 'backgammon.gameMode';
const CPU_LEVEL_STORAGE_KEY = 'backgammon.cpuLevel';
const MATCH_LENGTH_STORAGE_KEY = 'backgammon.matchLength';
const BOARD_THEME_STORAGE_KEY = 'backgammon.boardTheme';
const ANALYSIS_ENABLED_STORAGE_KEY = 'backgammon.analysisEnabled';
const COACHING_MODE_STORAGE_KEY = 'backgammon.coachingMode';
const BLUNDER_THRESHOLD_STORAGE_KEY = 'backgammon.blunderThreshold';

function readStoredCoachingMode(): CoachingMode {
  try {
    const saved = window.localStorage.getItem(COACHING_MODE_STORAGE_KEY);
    if (saved === 'OFF' || saved === 'ANALYSIS' || saved === 'TRAINING') {
      return saved;
    }
    const legacy = window.localStorage.getItem(ANALYSIS_ENABLED_STORAGE_KEY);
    if (legacy === 'false') {
      return 'OFF';
    }
    return 'ANALYSIS';
  } catch {
    return 'ANALYSIS';
  }
}

function readStoredBoardTheme(): BoardThemeId {
  try {
    const saved = window.localStorage.getItem(BOARD_THEME_STORAGE_KEY);
    if (saved && BOARD_THEMES.some((t) => t.id === saved)) {
      return saved as BoardThemeId;
    }
    return 'classic-walnut';
  } catch {
    return 'classic-walnut';
  }
}

function readStoredBlunderThreshold(): BlunderThresholdPreset {
  try {
    const saved = Number(window.localStorage.getItem(BLUNDER_THRESHOLD_STORAGE_KEY));
    if (saved === 0.04 || saved === 0.08 || saved === 0.12) {
      return saved;
    }
    return 0.08;
  } catch {
    return 0.08;
  }
}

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
  const [authUser, setAuthUser] = useState<AuthUser | null>(null);
  const [authChecking, setAuthChecking] = useState<boolean>(true);
  const [authNotice, setAuthNotice] = useState<string | null>(null);
  const [activePage, setActivePage] = useState<'play' | 'analysis'>('play');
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
  const [boardTheme, setBoardTheme] = useState<BoardThemeId>(readStoredBoardTheme);
  const [coachingMode, setCoachingMode] = useState<CoachingMode>(readStoredCoachingMode);
  const analysisEnabled = coachingMode !== 'OFF';
  const trainingEnabled = coachingMode === 'TRAINING';
  const [blunderThreshold, setBlunderThreshold] = useState<BlunderThresholdPreset>(readStoredBlunderThreshold);
  const [analysis, setAnalysis] = useState<MoveAnalysisResponse | null>(null);
  const [analysisLoading, setAnalysisLoading] = useState(false);
  const [analysisError, setAnalysisError] = useState<string | null>(null);
  const [suggestion, setSuggestion] = useState<MoveSuggestionResponse | null>(null);
  const [suggestionLoading, setSuggestionLoading] = useState(false);
  const [suggestionError, setSuggestionError] = useState<string | null>(null);
  const [showSuggestedMove, setShowSuggestedMove] = useState(false);
  const [doubleSuggestion, setDoubleSuggestion] = useState<DoubleSuggestionResponse | null>(null);
  const [doubleSuggestionLoading, setDoubleSuggestionLoading] = useState(false);
  const [doubleSuggestionError, setDoubleSuggestionError] = useState<string | null>(null);
  const [showSuggestedDouble, setShowSuggestedDouble] = useState(false);
  const [previewMode, setPreviewMode] = useState<BoardPreviewMode>('live');
  const [pendingRedoDecision, setPendingRedoDecision] = useState(false);
  const [showCorrectMove, setShowCorrectMove] = useState(false);
  const [newMatchModalOpen, setNewMatchModalOpen] = useState(false);
  const [resignModalOpen, setResignModalOpen] = useState(false);
  const [resignRejection, setResignRejection] = useState<string | null>(null);
  const [studyReportOpen, setStudyReportOpen] = useState(false);
  const [studyReport, setStudyReport] = useState<MatchStudyReportResponse | null>(null);
  const [studyReportLoading, setStudyReportLoading] = useState(false);
  const [studyReportError, setStudyReportError] = useState<string | null>(null);
  const [studyModel, setStudyModel] = useState<GeminiModelId>('gemini-4-hydrogen');
  const [studyPlayer, setStudyPlayer] = useState<Player>('WHITE');
  const [studyScope, setStudyScope] = useState<StudyScopePreset>('LAST_1');
  const [studyFromDate, setStudyFromDate] = useState<string>(() => {
    const d = new Date(Date.now() - 30 * 24 * 60 * 60 * 1000);
    return d.toISOString().slice(0, 10);
  });
  const [studyChatMessages, setStudyChatMessages] = useState<StudyChatMessage[]>([]);
  const [studyChatLoading, setStudyChatLoading] = useState(false);
  const [studyChatError, setStudyChatError] = useState<string | null>(null);
  const [studyMomentPreview, setStudyMomentPreview] = useState<{
    moment: KeyMoment;
    view: 'original' | 'played' | 'best';
  } | null>(null);
  const [sessionStats, setSessionStats] = useState<AnalysisSessionStats>({
    turnsAnalyzed: 0,
    blunderCount: 0,
    totalEquityLoss: 0,
  });

  const didInitRef = useRef(false);
  const cpuAutoRetryCountRef = useRef(0);
  const analysisNonceRef = useRef(0);
  const suggestionNonceRef = useRef(0);
  const lastSuggestionKeyRef = useRef<string | null>(null);
  const doubleSuggestionNonceRef = useRef(0);
  const lastDoubleSuggestionKeyRef = useRef<string | null>(null);
  const countedTurnsRef = useRef<Set<string>>(new Set());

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

  const handleChangeBoardTheme = (themeId: BoardThemeId) => {
    setBoardTheme(themeId);
    try {
      window.localStorage.setItem(BOARD_THEME_STORAGE_KEY, themeId);
    } catch {
      // ignore storage errors
    }
  };

  const resetAnalysisState = useCallback(() => {
    analysisNonceRef.current += 1;
    suggestionNonceRef.current += 1;
    lastSuggestionKeyRef.current = null;
    doubleSuggestionNonceRef.current += 1;
    lastDoubleSuggestionKeyRef.current = null;
    setAnalysis(null);
    setAnalysisLoading(false);
    setAnalysisError(null);
    setSuggestion(null);
    setSuggestionLoading(false);
    setSuggestionError(null);
    setShowSuggestedMove(false);
    setDoubleSuggestion(null);
    setDoubleSuggestionLoading(false);
    setDoubleSuggestionError(null);
    setShowSuggestedDouble(false);
    setPreviewMode('live');
    setPendingRedoDecision(false);
    setShowCorrectMove(false);
    setStudyReportOpen(false);
    setStudyReport(null);
    setStudyReportLoading(false);
    setStudyReportError(null);
    setStudyChatMessages([]);
    setStudyChatLoading(false);
    setStudyChatError(null);
    setStudyMomentPreview(null);
    setSessionStats({ turnsAnalyzed: 0, blunderCount: 0, totalEquityLoss: 0 });
    countedTurnsRef.current.clear();
  }, []);

  const fetchSuggestion = useCallback(async (gameId: string, key: string) => {
    const nonce = ++suggestionNonceRef.current;
    lastSuggestionKeyRef.current = key;
    setSuggestionLoading(true);
    setSuggestionError(null);
    try {
      const result = await suggestMove(gameId, { plies: 1 });
      if (suggestionNonceRef.current !== nonce) {
        return;
      }
      setSuggestion(result);
    } catch (err) {
      if (suggestionNonceRef.current !== nonce) {
        return;
      }
      setSuggestionError(err instanceof Error ? err.message : 'Failed to calculate suggestion');
    } finally {
      if (suggestionNonceRef.current === nonce) {
        setSuggestionLoading(false);
      }
    }
  }, []);

  const fetchDoubleSuggestion = useCallback(async (gameId: string, key: string) => {
    const nonce = ++doubleSuggestionNonceRef.current;
    lastDoubleSuggestionKeyRef.current = key;
    setDoubleSuggestionLoading(true);
    setDoubleSuggestionError(null);
    try {
      const result = await suggestDoubleResponse(gameId);
      if (doubleSuggestionNonceRef.current !== nonce) {
        return;
      }
      setDoubleSuggestion(result);
    } catch (err) {
      if (doubleSuggestionNonceRef.current !== nonce) {
        return;
      }
      setDoubleSuggestionError(
        err instanceof Error ? err.message : 'Failed to calculate double hints',
      );
    } finally {
      if (doubleSuggestionNonceRef.current === nonce) {
        setDoubleSuggestionLoading(false);
      }
    }
  }, []);

  const runTurnAnalysis = useCallback(
    async (
      gameId: string,
      threshold: BlunderThresholdPreset,
      options?: { pauseOnMistake?: boolean; resetSolutionVisibility?: boolean },
    ) => {
      const pauseOnMistake = options?.pauseOnMistake ?? false;
      const resetSolutionVisibility = options?.resetSolutionVisibility ?? true;
      const nonce = ++analysisNonceRef.current;
      setAnalysisLoading(true);
      setAnalysisError(null);
      setPreviewMode('live');
      if (resetSolutionVisibility) {
        setShowCorrectMove(false);
      }
      try {
        const result = await analyzeLastTurn(gameId, {
          blunderThreshold: threshold,
          plies: 1,
          includeExplanation: true,
        });
        if (analysisNonceRef.current !== nonce) {
          return;
        }
        setAnalysis(result);
        if (pauseOnMistake) {
          setPendingRedoDecision(result.isMistake);
        }
        const turnKey = `${result.gameId}:${result.gameNumber}:${result.turnNumber}`;
        if (!countedTurnsRef.current.has(turnKey)) {
          countedTurnsRef.current.add(turnKey);
          setSessionStats((prev) => ({
            turnsAnalyzed: prev.turnsAnalyzed + 1,
            blunderCount: prev.blunderCount + (result.isBlunder ? 1 : 0),
            totalEquityLoss: prev.totalEquityLoss + result.equityLoss,
          }));
        }
      } catch (err) {
        if (analysisNonceRef.current !== nonce) {
          return;
        }
        if (pauseOnMistake) {
          setPendingRedoDecision(false);
        }
        setAnalysisError(err instanceof Error ? err.message : 'Failed to analyze move');
      } finally {
        if (analysisNonceRef.current === nonce) {
          setAnalysisLoading(false);
        }
      }
    },
    [],
  );

  const handleChangeCoachingMode = (nextMode: CoachingMode) => {
    setCoachingMode(nextMode);
    try {
      window.localStorage.setItem(COACHING_MODE_STORAGE_KEY, nextMode);
      window.localStorage.setItem(ANALYSIS_ENABLED_STORAGE_KEY, String(nextMode !== 'OFF'));
    } catch {
      // ignore storage errors
    }
    if (nextMode === 'OFF') {
      setPreviewMode('live');
      setPendingRedoDecision(false);
      setShowCorrectMove(false);
    }
    if (nextMode !== 'TRAINING') {
      suggestionNonceRef.current += 1;
      lastSuggestionKeyRef.current = null;
      doubleSuggestionNonceRef.current += 1;
      lastDoubleSuggestionKeyRef.current = null;
      setSuggestion(null);
      setSuggestionLoading(false);
      setSuggestionError(null);
      setDoubleSuggestion(null);
      setDoubleSuggestionLoading(false);
      setDoubleSuggestionError(null);
      setPreviewMode((prev) => (prev === 'suggested' ? 'live' : prev));
    }
    setShowSuggestedMove(false);
    setShowSuggestedDouble(false);
  };

  const handleToggleShowSuggestedMove = () => {
    setShowSuggestedMove((prev) => {
      const next = !prev;
      if (!next && previewMode === 'suggested') {
        setPreviewMode('live');
      }
      return next;
    });
  };

  const handleToggleShowCorrectMove = () => {
    setShowCorrectMove((prev) => {
      const next = !prev;
      if (!next && previewMode === 'best') {
        setPreviewMode('live');
      }
      return next;
    });
  };

  const handleChangeBlunderThreshold = (next: BlunderThresholdPreset) => {
    setBlunderThreshold(next);
    try {
      window.localStorage.setItem(BLUNDER_THRESHOLD_STORAGE_KEY, String(next));
    } catch {
      // ignore storage errors
    }
    if (game && analysisEnabled && analysis) {
      void runTurnAnalysis(game.id, next, {
        pauseOnMistake: pendingRedoDecision,
        resetSolutionVisibility: false,
      });
    }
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
          ...(game.matchStarted ? {} : { matchLength }),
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
          ...(game.matchStarted ? {} : { matchLength }),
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

    // Only apply to the current game if the match has not started yet
    if (!game || game.matchStarted) return;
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
      setError(err instanceof Error ? err.message : 'Failed to update default match length');
    } finally {
      setLoading(false);
    }
  };

  const startNewGame = useCallback(
    async (config?: CreateGameRequest & { matchLength: MatchLength }) => {
      const mode = config?.gameMode ?? gameModeRef.current;
      const level = config?.cpuLevel ?? cpuLevelRef.current;
      const length = config?.matchLength ?? matchLengthRef.current;

      if (config) {
        setGameMode(mode);
        setCpuLevel(level);
        try {
          window.localStorage.setItem(MODE_STORAGE_KEY, mode);
          window.localStorage.setItem(CPU_LEVEL_STORAGE_KEY, level);
        } catch {
          // ignore storage errors
        }
      }

      setLoading(true);
      setError(null);
      setSelectedFrom(null);
      setRollAnimKey(0);
      setNewMatchModalOpen(false);
      setResignModalOpen(false);
      setResignRejection(null);
      resetAnalysisState();
      cpuAutoRetryCountRef.current = 0;
      try {
        const state = await createGame({
          gameMode: mode,
          cpuLevel: level,
          matchLength: length,
        });
        setGame(state);
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Failed to create match');
      } finally {
        setLoading(false);
      }
    },
    [resetAnalysisState],
  );

  // Validate existing auth session on startup
  useEffect(() => {
    let active = true;
    const token = getStoredAuthToken();
    if (!token) {
      setAuthChecking(false);
      return;
    }

    fetchCurrentUser(token)
      .then((user) => {
        if (!active) return;
        setAuthUser(user);
        setAuthNotice(null);
      })
      .catch((err) => {
        if (!active) return;
        clearStoredAuthToken();
        setAuthUser(null);
        setAuthNotice(
          err instanceof Error && !/authentication required/i.test(err.message)
            ? `Unable to verify previous session: ${err.message}`
            : 'Your session expired. Please sign in again.',
        );
      })
      .finally(() => {
        if (active) {
          setAuthChecking(false);
        }
      });

    return () => {
      active = false;
    };
  }, []);

  // Reset app session state if any backend call returns 401
  useEffect(() => {
    setUnauthorizedHandler(() => {
      didInitRef.current = false;
      setAuthUser(null);
      setActivePage('play');
      setGame(null);
      setSelectedFrom(null);
      setError(null);
      setNewMatchModalOpen(false);
      setResignModalOpen(false);
      setResignRejection(null);
      resetAnalysisState();
      setAuthNotice('Your session expired. Please sign in again.');
    });
    return () => setUnauthorizedHandler(null);
  }, [resetAnalysisState]);

  const handleAuthenticated = useCallback((auth: AuthResponse) => {
    didInitRef.current = false;
    setAuthNotice(null);
    setError(null);
    setAuthUser(auth.user);
  }, []);

  const handleSignOut = useCallback(async () => {
    const token = getStoredAuthToken();
    await logoutUser(token);
    didInitRef.current = false;
    setAuthUser(null);
    setActivePage('play');
    setGame(null);
    setSelectedFrom(null);
    setError(null);
    setNewMatchModalOpen(false);
    setResignModalOpen(false);
    setResignRejection(null);
    resetAnalysisState();
    setAuthNotice(null);
  }, [resetAnalysisState]);

  // Guard initial creation so React StrictMode doesn't create duplicate orphan match logs
  useEffect(() => {
    if (!authUser) {
      didInitRef.current = false;
      return;
    }
    if (didInitRef.current) {
      return;
    }
    didInitRef.current = true;
    void startNewGame();
  }, [authUser, startNewGame]);

  const isCpuTurn =
    game !== null &&
    game.gameMode === 'ONE_PLAYER' &&
    ((game.currentTurn === 'BLACK' &&
      (game.status === 'WAITING_FOR_ROLL' ||
        game.status === 'WAITING_FOR_MOVE' ||
        game.status === 'WAITING_FOR_CONFIRM')) ||
      (game.status === 'WAITING_FOR_DOUBLE_RESPONSE' &&
        game.doubleOfferedBy === 'WHITE'));

  // Automatically fetch pre-move training hints in Training Mode whenever it's a human player's turn to move
  useEffect(() => {
    if (!game || !trainingEnabled || isCpuTurn || game.status !== 'WAITING_FOR_MOVE') {
      suggestionNonceRef.current += 1;
      lastSuggestionKeyRef.current = null;
      setSuggestion(null);
      setSuggestionLoading(false);
      setSuggestionError(null);
      setShowSuggestedMove(false);
      setPreviewMode((prev) => (prev === 'suggested' ? 'live' : prev));
      return;
    }

    const posKey = `${game.id}:${game.gameNumber}:${game.currentTurn}:${game.remainingDice.join(',')}:${game.points.join(',')}:${game.whiteBar}:${game.blackBar}`;
    if (lastSuggestionKeyRef.current === posKey) {
      return;
    }
    setShowSuggestedMove(false);
    setPreviewMode((prev) => (prev === 'suggested' ? 'live' : prev));
    void fetchSuggestion(game.id, posKey);
  }, [game, trainingEnabled, isCpuTurn, fetchSuggestion]);

  // Automatically fetch Take/Pass training hints in Training Mode when facing a pending double
  useEffect(() => {
    if (
      !game ||
      !trainingEnabled ||
      isCpuTurn ||
      game.status !== 'WAITING_FOR_DOUBLE_RESPONSE' ||
      !game.doubleOfferedBy
    ) {
      doubleSuggestionNonceRef.current += 1;
      lastDoubleSuggestionKeyRef.current = null;
      setDoubleSuggestion(null);
      setDoubleSuggestionLoading(false);
      setDoubleSuggestionError(null);
      setShowSuggestedDouble(false);
      return;
    }

    const dblKey = `${game.id}:${game.gameNumber}:${game.doubleOfferedBy}:${game.cubeValue}:${game.points.join(',')}:${game.whiteBar}:${game.blackBar}`;
    if (lastDoubleSuggestionKeyRef.current === dblKey) {
      return;
    }
    setShowSuggestedDouble(false);
    void fetchDoubleSuggestion(game.id, dblKey);
  }, [game, trainingEnabled, isCpuTurn, fetchDoubleSuggestion]);

  // Automatic step-by-step CPU playback in 1-player mode with auto-sync retry
  // Pauses while real-time move analysis is running or awaiting the player's Redo/Keep choice
  useEffect(() => {
    if (!game || !isCpuTurn || analysisLoading || pendingRedoDecision) {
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
          updated.status !== 'WAITING_FOR_DOUBLE_RESPONSE' &&
          updated.status !== 'GAME_OVER' &&
          updated.status !== 'FINISHED'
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
  }, [game, isCpuTurn, analysisLoading, pendingRedoDecision, cpuRetryNonce]);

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
    setPreviewMode('live');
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
    setResignRejection(null);
    resetAnalysisState();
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
    setPreviewMode('live');
    setPendingRedoDecision(false);
    setShowCorrectMove(false);
    if (analysisEnabled) {
      // Mark analysis loading BEFORE confirmTurn so CPU playback waits for the analysis result
      setAnalysisLoading(true);
    }
    try {
      const updated = await confirmTurn(game.id, game);
      setGame(updated);
      if (analysisEnabled) {
        void runTurnAnalysis(updated.id, blunderThreshold, {
          pauseOnMistake: true,
          resetSolutionVisibility: true,
        });
      }
    } catch (err) {
      if (analysisEnabled) {
        setAnalysisLoading(false);
      }
      setError(err instanceof Error ? err.message : 'Failed to confirm turn');
    } finally {
      setLoading(false);
    }
  };

  const handleRedoMove = async () => {
    if (!game || loading || !game.canRedoTurn) return;
    setLoading(true);
    setError(null);
    setSelectedFrom(null);
    setPreviewMode('live');
    setPendingRedoDecision(false);
    setShowCorrectMove(false);
    try {
      const updated = await redoLastTurn(game.id, game);
      setGame(updated);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to redo move');
    } finally {
      setLoading(false);
    }
  };

  const handleResign = async (points: number) => {
    if (!game || loading) return;
    setLoading(true);
    setError(null);
    try {
      const updated = await resignGame(game.id, points, game);
      setGame(updated);
      if (updated.status === 'GAME_OVER' || updated.status === 'FINISHED') {
        setResignModalOpen(false);
        setResignRejection(null);
        setSelectedFrom(null);
        setPendingRedoDecision(false);
      } else {
        setResignRejection(updated.lastMessage || 'CPU rejected your resignation offer.');
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to resign game');
    } finally {
      setLoading(false);
    }
  };

  const handleExportMat = async () => {
    if (!game) return;
    setError(null);
    try {
      const { filename, content } = await exportMatchMat(game.id);
      const blob = new Blob([content], { type: 'text/plain;charset=utf-8' });
      const url = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url;
      link.download = filename;
      document.body.appendChild(link);
      link.click();
      document.body.removeChild(link);
      URL.revokeObjectURL(url);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to export Jellyfish .mat file');
    }
  };

  const handleKeepMove = () => {
    setPendingRedoDecision(false);
    setPreviewMode('live');
  };

  const handleGenerateStudyReport = async (overrides?: {
    model?: GeminiModelId;
    player?: Player;
    scope?: StudyScopePreset;
    fromDate?: string;
  }) => {
    if (!game) return;
    const modelToUse = overrides?.model ?? studyModel;
    const playerToUse = overrides?.player ?? studyPlayer;
    const scopeToUse = overrides?.scope ?? studyScope;
    const fromDateToUse = overrides?.fromDate ?? studyFromDate;
    setStudyReportLoading(true);
    setStudyReportError(null);
    setStudyChatMessages([]);
    setStudyChatError(null);
    try {
      const result = await generateStudyReport(game.id, {
        player: playerToUse,
        model: modelToUse,
        blunderThreshold,
        scope: scopeToUse,
        ...(scopeToUse === 'FROM_DATE' ? { fromDate: fromDateToUse } : {}),
      });
      setStudyReport(result);
    } catch (err) {
      setStudyReportError(
        err instanceof Error ? err.message : 'Failed to generate Post-Match Study Report',
      );
    } finally {
      setStudyReportLoading(false);
    }
  };

  const handleOpenStudyReport = () => {
    if (!game) return;
    setStudyReportOpen(true);
    const cacheValid =
      studyReport &&
      studyReport.gameId === game.id &&
      studyReport.analyzedPlayer === studyPlayer &&
      studyReport.scope === studyScope &&
      (studyReport.model === studyModel || studyReport.provider !== 'gemini');
    if (!cacheValid && !studyReportLoading) {
      void handleGenerateStudyReport();
    }
  };

  const handleInspectStudyMoment = (
    moment: KeyMoment,
    view: 'original' | 'played' | 'best',
  ) => {
    setStudyMomentPreview({ moment, view });
    setStudyReportOpen(false);
  };

  const handleAskStudyFollowUp = async (question: string) => {
    if (!game || !studyReport?.interactionId) return;
    setStudyChatMessages((prev) => [...prev, { role: 'user', text: question }]);
    setStudyChatLoading(true);
    setStudyChatError(null);
    try {
      const resp = await askStudyReportFollowUp(game.id, {
        interactionId: studyReport.interactionId,
        question,
        model: studyModel,
      });
      setStudyReport((prev) =>
        prev ? { ...prev, interactionId: resp.interactionId } : prev,
      );
      setStudyChatMessages((prev) => [
        ...prev,
        { role: 'coach', text: resp.answer, model: resp.model },
      ]);
    } catch (err) {
      setStudyChatError(
        err instanceof Error ? err.message : 'Failed to get coach response',
      );
    } finally {
      setStudyChatLoading(false);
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

      const matchingCombined = (game.combinedMoveOptions ?? []).find(
        (opt) => opt.fromPoint === selectedFrom && opt.toPoint === point,
      );
      if (matchingCombined) {
        setLoading(true);
        setError(null);
        try {
          const prevGame = game;
          const batchMoves = matchingCombined.moves.map((m) => ({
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

  const activeBoardTheme =
    BOARD_THEMES.find((t) => t.id === boardTheme) ?? BOARD_THEMES[0];

  const interactionPaused = loading || isCpuTurn || analysisLoading || pendingRedoDecision;
  const canRoll = game !== null && !interactionPaused && game.status === 'WAITING_FOR_ROLL';
  const currentTurnScore =
    game === null ? 0 : game.currentTurn === 'WHITE' ? game.whiteScore : game.blackScore;
  const canDouble =
    game !== null &&
    !interactionPaused &&
    game.canDouble &&
    currentTurnScore + game.cubeValue < game.matchLength;
  const showDoubleResponse =
    game !== null && !interactionPaused && game.status === 'WAITING_FOR_DOUBLE_RESPONSE';

  const canPreviewBest = Boolean(
    analysis && (showCorrectMove || analysis.isBestMove || analysis.forcedMove),
  );
  let previewBoard: BoardPreview | null = null;
  let previewLabel: string | null = null;
  if (analysis && previewMode !== 'live') {
    if (previewMode === 'original') {
      previewBoard = analysis.originalBoard;
      previewLabel = `Before ${analysis.player}'s ${analysis.dice.join('-')} roll`;
    } else if (previewMode === 'played') {
      previewBoard = analysis.playedMove.resultingBoard;
      previewLabel = `After Played Move (${analysis.playedMove.notation})`;
    } else if (previewMode === 'best' && canPreviewBest) {
      previewBoard = analysis.bestMove.resultingBoard;
      previewLabel = `After Best Move (${analysis.bestMove.notation})`;
    }
  }
  if (previewMode === 'suggested' && showSuggestedMove && suggestion) {
    previewBoard = suggestion.bestMove.resultingBoard;
    previewLabel = `Suggested Move (${suggestion.bestMove.notation})`;
  }
  if (studyMomentPreview) {
    const { moment, view } = studyMomentPreview;
    if (view === 'original') {
      previewBoard = moment.originalBoard;
      previewLabel = `Study Moment · G${moment.gameNumber} T${moment.turnNumber} Before (${moment.dice.join('-')})`;
    } else if (view === 'played') {
      previewBoard = moment.playedBoard;
      previewLabel = `Study Moment · G${moment.gameNumber} T${moment.turnNumber} Played (${moment.playedNotation})`;
    } else {
      previewBoard = moment.bestBoard;
      previewLabel = `Study Moment · G${moment.gameNumber} T${moment.turnNumber} Best (${moment.bestNotation})`;
    }
  }

  if (authChecking) {
    return (
      <div className="auth-page">
        <div className="loading-box">Checking authentication session...</div>
      </div>
    );
  }

  if (!authUser) {
    return <AuthScreen notice={authNotice} onAuthenticated={handleAuthenticated} />;
  }

  return (
    <div className={`app ${analysisEnabled || activePage === 'analysis' ? 'app-with-analysis' : ''}`}>
      <header className="app-header">
        <div className="header-brand-group">
          <h1>Backgammon</h1>
          <nav className="segmented-control header-nav-toggle" aria-label="Primary navigation">
            <button
              type="button"
              className={`segmented-btn ${activePage === 'play' ? 'segmented-btn-active' : ''}`}
              onClick={() => setActivePage('play')}
              aria-current={activePage === 'play' ? 'page' : undefined}
            >
              Play
            </button>
            <button
              type="button"
              className={`segmented-btn ${activePage === 'analysis' ? 'segmented-btn-active' : ''}`}
              onClick={() => setActivePage('analysis')}
              aria-current={activePage === 'analysis' ? 'page' : undefined}
            >
              Analysis
            </button>
          </nav>
        </div>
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
          <span className="user-badge" title={`Signed in as ${authUser.username}`}>
            {authUser.username}
          </span>
          <button
            type="button"
            className="btn sign-out-btn"
            onClick={() => void handleSignOut()}
            disabled={loading}
          >
            Sign Out
          </button>
          <OptionsMenu
            soundEnabled={soundEnabled}
            onToggleSound={handleToggleSound}
            boardTheme={boardTheme}
            onChangeBoardTheme={handleChangeBoardTheme}
            coachingMode={coachingMode}
            onChangeCoachingMode={handleChangeCoachingMode}
            blunderThreshold={blunderThreshold}
            onChangeBlunderThreshold={handleChangeBlunderThreshold}
            gameMode={gameMode}
            onChangeGameMode={handleChangeGameMode}
            cpuLevel={cpuLevel}
            onChangeCpuLevel={handleChangeCpuLevel}
            matchLength={matchLength}
            activeMatchLength={game?.matchLength ?? matchLength}
            matchStarted={game?.matchStarted ?? false}
            onChangeMatchLength={handleChangeMatchLength}
            onExportMat={game ? () => void handleExportMat() : undefined}
            onOpenStudyReport={game ? handleOpenStudyReport : undefined}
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

      {activePage === 'analysis' ? (
        <MatchHistoryPage
          boardTheme={activeBoardTheme}
          onChangeBoardTheme={handleChangeBoardTheme}
          authUsername={authUser.username}
        />
      ) : game ? (
        <>
          <Controls
            game={game}
            loading={loading}
            isCpuTurn={isCpuTurn}
            onReset={handleReset}
            onNewGame={() => setNewMatchModalOpen(true)}
            onNextGame={handleNextGame}
            onOpenResign={() => {
              setResignRejection(null);
              setResignModalOpen(true);
            }}
            onOpenStudyReport={handleOpenStudyReport}
            canStudyReport={true}
          />
          <div className={`game-main ${analysisEnabled ? 'game-main-with-analysis' : ''}`}>
            <Board
              game={game}
              boardTheme={activeBoardTheme}
              selectedFrom={selectedFrom}
              onSelectPoint={handleSelectPoint}
              disabled={interactionPaused}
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
              previewBoard={previewBoard}
              previewLabel={previewLabel}
              onExitPreview={() => {
                setPreviewMode('live');
                setStudyMomentPreview(null);
              }}
              mistakePrompt={
                analysisEnabled && pendingRedoDecision && analysis && analysis.isMistake
                  ? {
                      analysis,
                      canRedoTurn: game.canRedoTurn,
                      showCorrectMove,
                      onRedoMove: () => void handleRedoMove(),
                      onKeepMove: handleKeepMove,
                      onToggleShowCorrectMove: handleToggleShowCorrectMove,
                    }
                  : null
              }
              cpuOutcomeNotice={(() => {
                if (
                  game.gameMode === 'ONE_PLAYER' &&
                  game.gameWinner === 'WHITE' &&
                  (game.status === 'GAME_OVER' || game.status === 'FINISHED')
                ) {
                  const refusedDouble = /BLACK declined the double/i.test(game.lastMessage);
                  const cpuResigned = /BLACK resigned/i.test(game.lastMessage);
                  if (refusedDouble || cpuResigned) {
                    return {
                      kind: refusedDouble ? ('double-refused' as const) : ('resigned' as const),
                      wonMatch: game.status === 'FINISHED' && game.winner === 'WHITE',
                      gameNumber: game.gameNumber,
                      matchLength: game.matchLength,
                      whiteScore: game.whiteScore,
                      blackScore: game.blackScore,
                      message: game.lastMessage,
                      onNextGame: () => void handleNextGame(),
                      onNewMatch: () => setNewMatchModalOpen(true),
                    };
                  }
                }
                return null;
              })()}
            />
            {analysisEnabled ? (
              <AnalysisPanel
                coachingMode={coachingMode}
                onChangeCoachingMode={handleChangeCoachingMode}
                analysis={analysis}
                loading={analysisLoading}
                error={analysisError}
                suggestion={suggestion}
                suggestionLoading={suggestionLoading}
                suggestionError={suggestionError}
                showSuggestedMove={showSuggestedMove}
                onToggleShowSuggestedMove={handleToggleShowSuggestedMove}
                onRetrySuggest={
                  game && game.status === 'WAITING_FOR_MOVE'
                    ? () => {
                        const posKey = `${game.id}:${game.gameNumber}:${game.currentTurn}:${game.remainingDice.join(',')}:${game.points.join(',')}:${game.whiteBar}:${game.blackBar}`;
                        void fetchSuggestion(game.id, posKey);
                      }
                    : undefined
                }
                doubleSuggestion={doubleSuggestion}
                doubleSuggestionLoading={doubleSuggestionLoading}
                doubleSuggestionError={doubleSuggestionError}
                showSuggestedDouble={showSuggestedDouble}
                onToggleShowSuggestedDouble={() => setShowSuggestedDouble((prev) => !prev)}
                onRetryDoubleSuggest={
                  game &&
                  !isCpuTurn &&
                  game.status === 'WAITING_FOR_DOUBLE_RESPONSE' &&
                  game.doubleOfferedBy
                    ? () => {
                        const dblKey = `${game.id}:${game.gameNumber}:${game.doubleOfferedBy}:${game.cubeValue}:${game.points.join(',')}:${game.whiteBar}:${game.blackBar}`;
                        void fetchDoubleSuggestion(game.id, dblKey);
                      }
                    : undefined
                }
                waitingForDoubleResponse={
                  game.status === 'WAITING_FOR_DOUBLE_RESPONSE' && !isCpuTurn
                }
                waitingForConfirm={game.status === 'WAITING_FOR_CONFIRM'}
                isCpuTurn={isCpuTurn}
                previewMode={previewMode}
                onChangePreviewMode={setPreviewMode}
                stats={sessionStats}
                showCorrectMove={showCorrectMove}
                onToggleShowCorrectMove={handleToggleShowCorrectMove}
                onRetryAnalyze={
                  game
                    ? () =>
                        void runTurnAnalysis(game.id, blunderThreshold, {
                          pauseOnMistake: pendingRedoDecision,
                          resetSolutionVisibility: false,
                        })
                    : undefined
                }
                onExportMat={() => void handleExportMat()}
                onOpenStudyReport={handleOpenStudyReport}
              />
            ) : null}
          </div>
        </>
      ) : (
        <div className="loading-box">Connecting to Backgammon backend...</div>
      )}

      <NewMatchModal
        open={newMatchModalOpen}
        initialGameMode={gameMode}
        initialCpuLevel={cpuLevel}
        defaultMatchLength={matchLength}
        loading={loading}
        onCancel={() => setNewMatchModalOpen(false)}
        onStartMatch={(config) => void startNewGame(config)}
      />
      {game ? (
        <ResignModal
          open={resignModalOpen}
          game={game}
          loading={loading}
          rejectionMessage={resignRejection}
          onCancel={() => {
            setResignModalOpen(false);
            setResignRejection(null);
          }}
          onConfirmResign={(points) => void handleResign(points)}
        />
      ) : null}
      {game ? (
        <MatchStudyReportModal
          open={studyReportOpen}
          game={game}
          report={studyReport}
          loading={studyReportLoading}
          error={studyReportError}
          selectedModel={studyModel}
          selectedPlayer={studyPlayer}
          selectedScope={studyScope}
          selectedFromDate={studyFromDate}
          onChangeModel={setStudyModel}
          onChangePlayer={setStudyPlayer}
          onChangeScope={setStudyScope}
          onChangeFromDate={setStudyFromDate}
          onGenerate={(overrides) => void handleGenerateStudyReport(overrides)}
          onClose={() => setStudyReportOpen(false)}
          onInspectMoment={handleInspectStudyMoment}
          onAskFollowUp={(q) => void handleAskStudyFollowUp(q)}
          chatMessages={studyChatMessages}
          chatLoading={studyChatLoading}
          chatError={studyChatError}
        />
      ) : null}
    </div>
  );
};

export default App;
