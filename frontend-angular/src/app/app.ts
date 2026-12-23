import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { AuthResponse, AuthUser } from './models/auth.models';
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
} from './models/game.models';
import { AuthApiService } from './services/auth-api.service';
import { ApiError, GameApiService } from './services/game-api.service';
import { SoundEffectsService } from './services/sound-effects.service';
import { AnalysisPanelComponent, AnalysisSessionStats } from './components/analysis-panel.component';
import { AuthScreenComponent } from './components/auth-screen.component';
import { BoardComponent, CpuOutcomeNoticeData } from './components/board.component';
import { ControlsComponent } from './components/controls.component';
import { MatchHistoryPageComponent } from './components/match-history-page.component';
import { MatchStudyReportModalComponent } from './components/match-study-report-modal.component';
import { NewMatchModalComponent } from './components/new-match-modal.component';
import { OptionsMenuComponent } from './components/options-menu.component';
import { ResignModalComponent } from './components/resign-modal.component';

const SOUND_KEY = 'backgammon.soundEnabled';
const MODE_KEY = 'backgammon.gameMode';
const CPU_KEY = 'backgammon.cpuLevel';
const MATCH_LEN_KEY = 'backgammon.matchLength';
const THEME_KEY = 'backgammon.boardTheme';
const COACHING_KEY = 'backgammon.coachingMode';
const THRESHOLD_KEY = 'backgammon.blunderThreshold';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [
    AuthScreenComponent,
    ControlsComponent,
    BoardComponent,
    OptionsMenuComponent,
    AnalysisPanelComponent,
    MatchHistoryPageComponent,
    NewMatchModalComponent,
    ResignModalComponent,
    MatchStudyReportModalComponent,
  ],
  templateUrl: './app.html',
})
export class App implements OnInit, OnDestroy {
  private readonly authApi = inject(AuthApiService);
  private readonly gameApi = inject(GameApiService);
  private readonly sound = inject(SoundEffectsService);

  readonly authUser = signal<AuthUser | null>(null);
  readonly authChecking = signal(true);
  readonly authNotice = signal<string | null>(null);
  readonly activePage = signal<'play' | 'analysis'>('play');

  readonly game = signal<GameState | null>(null);
  readonly selectedFrom = signal<number | null>(null);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly rollAnimKey = signal(0);

  readonly soundEnabled = signal<boolean>(this.readStorage(SOUND_KEY) !== 'false');
  readonly gameMode = signal<GameMode>(this.readStorage(MODE_KEY) === 'ONE_PLAYER' ? 'ONE_PLAYER' : 'TWO_PLAYER');
  readonly cpuLevel = signal<CpuLevel>(this.readCpuLevel());
  readonly matchLength = signal<MatchLength>(this.readMatchLength());
  readonly boardTheme = signal<BoardThemeId>(this.readBoardTheme());
  readonly coachingMode = signal<CoachingMode>(this.readCoachingMode());
  readonly blunderThreshold = signal<BlunderThresholdPreset>(this.readThreshold());

  readonly analysisEnabled = computed(() => this.coachingMode() !== 'OFF');
  readonly trainingEnabled = computed(() => this.coachingMode() === 'TRAINING');
  readonly activeBoardTheme = computed(
    () => BOARD_THEMES.find((t) => t.id === this.boardTheme()) ?? BOARD_THEMES[0],
  );

  readonly analysis = signal<MoveAnalysisResponse | null>(null);
  readonly analysisLoading = signal(false);
  readonly analysisError = signal<string | null>(null);
  readonly suggestion = signal<MoveSuggestionResponse | null>(null);
  readonly suggestionLoading = signal(false);
  readonly suggestionError = signal<string | null>(null);
  readonly showSuggestedMove = signal(false);
  readonly doubleSuggestion = signal<DoubleSuggestionResponse | null>(null);
  readonly doubleSuggestionLoading = signal(false);
  readonly doubleSuggestionError = signal<string | null>(null);
  readonly showSuggestedDouble = signal(false);
  readonly previewMode = signal<BoardPreviewMode>('live');
  readonly pendingRedoDecision = signal(false);
  readonly showCorrectMove = signal(false);
  readonly sessionStats = signal<AnalysisSessionStats>({ turnsAnalyzed: 0, blunderCount: 0, totalEquityLoss: 0 });

  readonly newMatchModalOpen = signal(false);
  readonly resignModalOpen = signal(false);
  readonly resignRejection = signal<string | null>(null);

  readonly studyReportOpen = signal(false);
  readonly studyReport = signal<MatchStudyReportResponse | null>(null);
  readonly studyReportLoading = signal(false);
  readonly studyReportError = signal<string | null>(null);
  readonly studyModel = signal<GeminiModelId>('gemini-4-hydrogen');
  readonly studyPlayer = signal<Player>('WHITE');
  readonly studyScope = signal<StudyScopePreset>('LAST_1');
  readonly studyFromDate = signal(new Date(Date.now() - 30 * 24 * 60 * 60 * 1000).toISOString().slice(0, 10));
  readonly studyChatMessages = signal<StudyChatMessage[]>([]);
  readonly studyChatLoading = signal(false);
  readonly studyChatError = signal<string | null>(null);
  readonly studyMomentPreview = signal<{ moment: KeyMoment; view: 'original' | 'played' | 'best' } | null>(null);

  readonly isCpuTurn = computed(() => {
    const g = this.game();
    if (!g || g.gameMode !== 'ONE_PLAYER') return false;
    return (
      (g.currentTurn === 'BLACK' &&
        (g.status === 'WAITING_FOR_ROLL' || g.status === 'WAITING_FOR_MOVE' || g.status === 'WAITING_FOR_CONFIRM')) ||
      (g.status === 'WAITING_FOR_DOUBLE_RESPONSE' && g.doubleOfferedBy === 'WHITE')
    );
  });

  readonly interactionPaused = computed(
    () => this.loading() || this.isCpuTurn() || this.analysisLoading() || this.pendingRedoDecision(),
  );

  readonly canRoll = computed(() => {
    const g = this.game();
    return g !== null && !this.interactionPaused() && g.status === 'WAITING_FOR_ROLL';
  });

  readonly canDouble = computed(() => {
    const g = this.game();
    if (!g || this.interactionPaused() || !g.canDouble) return false;
    const score = g.currentTurn === 'WHITE' ? g.whiteScore : g.blackScore;
    return score + g.cubeValue < g.matchLength;
  });

  readonly showDoubleResponse = computed(() => {
    const g = this.game();
    return g !== null && !this.interactionPaused() && g.status === 'WAITING_FOR_DOUBLE_RESPONSE';
  });

  readonly cpuOutcomeNotice = computed<CpuOutcomeNoticeData | null>(() => {
    const g = this.game();
    if (!g || g.gameMode !== 'ONE_PLAYER' || g.gameWinner !== 'WHITE') return null;
    if (g.status !== 'GAME_OVER' && g.status !== 'FINISHED') return null;
    const refusedDouble = /BLACK declined the double/i.test(g.lastMessage);
    const cpuResigned = /BLACK resigned/i.test(g.lastMessage);
    if (!refusedDouble && !cpuResigned) return null;
    return {
      kind: refusedDouble ? 'double-refused' : 'resigned',
      wonMatch: g.status === 'FINISHED' && g.winner === 'WHITE',
      gameNumber: g.gameNumber,
      matchLength: g.matchLength,
      whiteScore: g.whiteScore,
      blackScore: g.blackScore,
      message: g.lastMessage,
    };
  });

  readonly activePreview = computed<{ board: BoardPreview | null; label: string | null }>(() => {
    const sm = this.studyMomentPreview();
    if (sm) {
      const { moment, view } = sm;
      const prefix = `Study Moment · G${moment.gameNumber} T${moment.turnNumber}`;
      if (view === 'original') return { board: moment.originalBoard, label: `${prefix} Before (${moment.dice.join('-')})` };
      if (view === 'played') return { board: moment.playedBoard, label: `${prefix} Played (${moment.playedNotation})` };
      return { board: moment.bestBoard, label: `${prefix} Best (${moment.bestNotation})` };
    }
    const mode = this.previewMode();
    if (mode === 'suggested' && this.showSuggestedMove() && this.suggestion()) {
      const sug = this.suggestion()!;
      return { board: sug.bestMove.resultingBoard, label: `Suggested Move (${sug.bestMove.notation})` };
    }
    const a = this.analysis();
    if (a && mode !== 'live') {
      const canBest = this.showCorrectMove() || a.isBestMove || a.forcedMove;
      if (mode === 'original') return { board: a.originalBoard, label: `Before ${a.player}'s ${a.dice.join('-')} roll` };
      if (mode === 'played') return { board: a.playedMove.resultingBoard, label: `After Played Move (${a.playedMove.notation})` };
      if (mode === 'best' && canBest) return { board: a.bestMove.resultingBoard, label: `After Best Move (${a.bestMove.notation})` };
    }
    return { board: null, label: null };
  });

  private cpuTimerId?: number;
  private cpuRetryCount = 0;
  private analysisNonce = 0;
  private suggestionNonce = 0;
  private doubleSuggestionNonce = 0;
  private lastSuggestionKey: string | null = null;
  private lastDoubleSuggestionKey: string | null = null;
  private countedTurns = new Set<string>();

  ngOnInit(): void {
    this.authApi.setUnauthorizedHandler(() => {
      this.clearCpuTimer();
      this.authUser.set(null);
      this.activePage.set('play');
      this.game.set(null);
      this.selectedFrom.set(null);
      this.error.set(null);
      this.resetAnalysisState();
      this.authNotice.set('Your session expired. Please sign in again.');
    });

    const token = this.authApi.getStoredAuthToken();
    if (!token) {
      this.authChecking.set(false);
      return;
    }

    this.authApi
      .fetchCurrentUser(token)
      .then((user) => {
        this.authUser.set(user);
        this.authNotice.set(null);
        void this.startNewGame();
      })
      .catch((err) => {
        this.authApi.clearStoredAuthToken();
        this.authUser.set(null);
        this.authNotice.set(
          err instanceof Error && !/authentication required/i.test(err.message)
            ? `Unable to verify previous session: ${err.message}`
            : 'Your session expired. Please sign in again.',
        );
      })
      .finally(() => this.authChecking.set(false));
  }

  ngOnDestroy(): void {
    this.clearCpuTimer();
    this.authApi.setUnauthorizedHandler(null);
  }

  handleAuthenticated(auth: AuthResponse): void {
    this.authNotice.set(null);
    this.error.set(null);
    this.authUser.set(auth.user);
    void this.startNewGame();
  }

  async handleSignOut(): Promise<void> {
    this.clearCpuTimer();
    await this.authApi.logoutUser(this.authApi.getStoredAuthToken());
    this.authUser.set(null);
    this.activePage.set('play');
    this.game.set(null);
    this.selectedFrom.set(null);
    this.error.set(null);
    this.resetAnalysisState();
    this.authNotice.set(null);
  }

  handleToggleSound(): void {
    const next = !this.soundEnabled();
    this.soundEnabled.set(next);
    this.writeStorage(SOUND_KEY, String(next));
  }

  handleChangeBoardTheme(themeId: BoardThemeId): void {
    this.boardTheme.set(themeId);
    this.writeStorage(THEME_KEY, themeId);
  }

  handleChangeCoachingMode(mode: CoachingMode): void {
    this.coachingMode.set(mode);
    this.writeStorage(COACHING_KEY, mode);
    if (mode === 'OFF') {
      this.previewMode.set('live');
      this.pendingRedoDecision.set(false);
      this.showCorrectMove.set(false);
    }
    if (mode !== 'TRAINING') {
      this.suggestionNonce++;
      this.lastSuggestionKey = null;
      this.doubleSuggestionNonce++;
      this.lastDoubleSuggestionKey = null;
      this.suggestion.set(null);
      this.doubleSuggestion.set(null);
      if (this.previewMode() === 'suggested') this.previewMode.set('live');
    }
    this.showSuggestedMove.set(false);
    this.showSuggestedDouble.set(false);
    this.scheduleBackgroundEffects();
  }

  handleChangeBlunderThreshold(threshold: BlunderThresholdPreset): void {
    this.blunderThreshold.set(threshold);
    this.writeStorage(THRESHOLD_KEY, String(threshold));
    const g = this.game();
    if (g && this.analysisEnabled() && this.analysis()) {
      void this.runTurnAnalysis(g.id, threshold, { pauseOnMistake: this.pendingRedoDecision(), resetSolutionVisibility: false });
    }
  }

  async handleChangeGameMode(nextMode: GameMode): Promise<void> {
    this.gameMode.set(nextMode);
    this.writeStorage(MODE_KEY, nextMode);
    const g = this.game();
    if (!g) return;
    this.loading.set(true);
    this.error.set(null);
    this.selectedFrom.set(null);
    this.cpuRetryCount = 0;
    try {
      const updated = await this.gameApi.updateGameSettings(
        g.id,
        { gameMode: nextMode, cpuLevel: this.cpuLevel(), ...(g.matchStarted ? {} : { matchLength: this.matchLength() }) },
        g,
      );
      this.setGameAndSchedule(updated);
    } catch (err) {
      this.error.set(err instanceof Error ? err.message : 'Failed to update player mode');
    } finally {
      this.loading.set(false);
    }
  }

  async handleChangeCpuLevel(nextLevel: CpuLevel): Promise<void> {
    this.cpuLevel.set(nextLevel);
    this.writeStorage(CPU_KEY, nextLevel);
    const g = this.game();
    if (!g) return;
    this.loading.set(true);
    this.error.set(null);
    this.cpuRetryCount = 0;
    try {
      const updated = await this.gameApi.updateGameSettings(
        g.id,
        { gameMode: this.gameMode(), cpuLevel: nextLevel, ...(g.matchStarted ? {} : { matchLength: this.matchLength() }) },
        g,
      );
      this.setGameAndSchedule(updated);
    } catch (err) {
      this.error.set(err instanceof Error ? err.message : 'Failed to update CPU level');
    } finally {
      this.loading.set(false);
    }
  }

  async handleChangeMatchLength(nextLength: MatchLength): Promise<void> {
    this.matchLength.set(nextLength);
    this.writeStorage(MATCH_LEN_KEY, String(nextLength));
    const g = this.game();
    if (!g || g.matchStarted) return;
    this.loading.set(true);
    this.error.set(null);
    this.selectedFrom.set(null);
    try {
      const updated = await this.gameApi.updateGameSettings(
        g.id,
        { gameMode: this.gameMode(), cpuLevel: this.cpuLevel(), matchLength: nextLength },
        g,
      );
      this.setGameAndSchedule(updated);
    } catch (err) {
      this.error.set(err instanceof Error ? err.message : 'Failed to update match length');
    } finally {
      this.loading.set(false);
    }
  }

  async startNewGame(config?: CreateGameRequest & { matchLength: MatchLength }): Promise<void> {
    const mode = config?.gameMode ?? this.gameMode();
    const level = config?.cpuLevel ?? this.cpuLevel();
    const length = config?.matchLength ?? this.matchLength();
    if (config) {
      this.gameMode.set(mode);
      this.cpuLevel.set(level);
      this.writeStorage(MODE_KEY, mode);
      this.writeStorage(CPU_KEY, level);
    }
    this.clearCpuTimer();
    this.loading.set(true);
    this.error.set(null);
    this.selectedFrom.set(null);
    this.rollAnimKey.set(0);
    this.newMatchModalOpen.set(false);
    this.resignModalOpen.set(false);
    this.resignRejection.set(null);
    this.resetAnalysisState();
    this.cpuRetryCount = 0;
    try {
      const state = await this.gameApi.createGame({ gameMode: mode, cpuLevel: level, matchLength: length });
      this.setGameAndSchedule(state);
    } catch (err) {
      this.error.set(err instanceof Error ? err.message : 'Failed to create match');
    } finally {
      this.loading.set(false);
    }
  }

  async handleRecoverFromError(): Promise<void> {
    const g = this.game();
    if (!g) { await this.startNewGame(); return; }
    this.loading.set(true);
    this.error.set(null);
    this.selectedFrom.set(null);
    this.cpuRetryCount = 0;
    try {
      const synced = await this.gameApi.getGame(g.id);
      this.setGameAndSchedule(synced);
    } catch (err) {
      this.error.set(err instanceof Error ? err.message : 'Failed to sync with backend');
    } finally {
      this.loading.set(false);
    }
  }

  async handleRoll(): Promise<void> {
    const g = this.game();
    if (!g || this.isCpuTurn() || g.status !== 'WAITING_FOR_ROLL') return;
    this.loading.set(true);
    this.error.set(null);
    this.selectedFrom.set(null);
    this.previewMode.set('live');
    try {
      const state = await this.gameApi.rollDice(g.id, g);
      this.rollAnimKey.update((k) => k + 1);
      this.sound.play('diceRoll', this.soundEnabled());
      this.setGameAndSchedule(state);
    } catch (err) {
      this.error.set(err instanceof Error ? err.message : 'Failed to roll dice');
    } finally {
      this.loading.set(false);
    }
  }

  async handleOfferDouble(): Promise<void> {
    const g = this.game();
    if (!g || this.isCpuTurn() || !g.canDouble) return;
    this.loading.set(true);
    this.error.set(null);
    this.selectedFrom.set(null);
    try {
      this.setGameAndSchedule(await this.gameApi.offerDouble(g.id, g));
    } catch (err) {
      this.error.set(err instanceof Error ? err.message : 'Failed to offer double');
    } finally {
      this.loading.set(false);
    }
  }

  async handleRespondDouble(accept: boolean): Promise<void> {
    const g = this.game();
    if (!g || this.isCpuTurn() || g.status !== 'WAITING_FOR_DOUBLE_RESPONSE') return;
    this.loading.set(true);
    this.error.set(null);
    this.selectedFrom.set(null);
    try {
      this.setGameAndSchedule(await this.gameApi.respondToDouble(g.id, accept, g));
    } catch (err) {
      this.error.set(err instanceof Error ? err.message : 'Failed to respond to double');
    } finally {
      this.loading.set(false);
    }
  }

  async handleNextGame(): Promise<void> {
    const g = this.game();
    if (!g || g.status !== 'GAME_OVER') return;
    this.loading.set(true);
    this.error.set(null);
    this.selectedFrom.set(null);
    this.rollAnimKey.set(0);
    this.cpuRetryCount = 0;
    try {
      this.setGameAndSchedule(await this.gameApi.startNextGame(g.id, g));
    } catch (err) {
      this.error.set(err instanceof Error ? err.message : 'Failed to start next game');
    } finally {
      this.loading.set(false);
    }
  }

  async handleReset(): Promise<void> {
    const g = this.game();
    if (!g) return;
    this.clearCpuTimer();
    this.loading.set(true);
    this.error.set(null);
    this.selectedFrom.set(null);
    this.rollAnimKey.set(0);
    this.resignRejection.set(null);
    this.resetAnalysisState();
    this.cpuRetryCount = 0;
    try {
      this.setGameAndSchedule(await this.gameApi.resetGame(g.id, g));
    } catch (err) {
      this.error.set(err instanceof Error ? err.message : 'Failed to reset game');
    } finally {
      this.loading.set(false);
    }
  }

  async handleUndo(): Promise<void> {
    const g = this.game();
    if (!g || this.loading() || this.isCpuTurn() || !g.canUndo) return;
    this.loading.set(true);
    this.error.set(null);
    this.selectedFrom.set(null);
    try {
      this.setGameAndSchedule(await this.gameApi.undoMove(g.id, g));
    } catch (err) {
      this.error.set(err instanceof Error ? err.message : 'Failed to undo move');
    } finally {
      this.loading.set(false);
    }
  }

  async handleConfirm(): Promise<void> {
    const g = this.game();
    if (!g || this.loading() || this.isCpuTurn() || !g.canConfirm) return;
    this.loading.set(true);
    this.error.set(null);
    this.selectedFrom.set(null);
    this.previewMode.set('live');
    this.pendingRedoDecision.set(false);
    this.showCorrectMove.set(false);
    if (this.analysisEnabled()) this.analysisLoading.set(true);
    try {
      const updated = await this.gameApi.confirmTurn(g.id, g);
      this.setGameAndSchedule(updated);
      if (this.analysisEnabled()) {
        void this.runTurnAnalysis(updated.id, this.blunderThreshold(), { pauseOnMistake: true, resetSolutionVisibility: true });
      }
    } catch (err) {
      if (this.analysisEnabled()) this.analysisLoading.set(false);
      this.error.set(err instanceof Error ? err.message : 'Failed to confirm turn');
    } finally {
      this.loading.set(false);
    }
  }

  async handleRedoMove(): Promise<void> {
    const g = this.game();
    if (!g || this.loading() || !g.canRedoTurn) return;
    this.loading.set(true);
    this.error.set(null);
    this.selectedFrom.set(null);
    this.previewMode.set('live');
    this.pendingRedoDecision.set(false);
    this.showCorrectMove.set(false);
    try {
      this.setGameAndSchedule(await this.gameApi.redoLastTurn(g.id, g));
    } catch (err) {
      this.error.set(err instanceof Error ? err.message : 'Failed to redo move');
    } finally {
      this.loading.set(false);
    }
  }

  handleKeepMove(): void {
    this.pendingRedoDecision.set(false);
    this.previewMode.set('live');
    this.scheduleBackgroundEffects();
  }

  async handleResign(points: number): Promise<void> {
    const g = this.game();
    if (!g || this.loading()) return;
    this.loading.set(true);
    this.error.set(null);
    try {
      const updated = await this.gameApi.resignGame(g.id, points, g);
      this.setGameAndSchedule(updated);
      if (updated.status === 'GAME_OVER' || updated.status === 'FINISHED') {
        this.resignModalOpen.set(false);
        this.resignRejection.set(null);
        this.selectedFrom.set(null);
        this.pendingRedoDecision.set(false);
      } else {
        this.resignRejection.set(updated.lastMessage || 'CPU rejected your resignation offer.');
      }
    } catch (err) {
      this.error.set(err instanceof Error ? err.message : 'Failed to resign game');
    } finally {
      this.loading.set(false);
    }
  }

  async handleExportMat(): Promise<void> {
    const g = this.game();
    if (!g) return;
    try {
      const { filename, content } = await this.gameApi.exportMatchMat(g.id);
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
      this.error.set(err instanceof Error ? err.message : 'Failed to export Jellyfish .mat file');
    }
  }

  handleOpenStudyReport(): void {
    const g = this.game();
    if (!g) return;
    this.studyReportOpen.set(true);
    const r = this.studyReport();
    const cacheValid =
      r &&
      r.gameId === g.id &&
      r.analyzedPlayer === this.studyPlayer() &&
      r.scope === this.studyScope() &&
      (r.model === this.studyModel() || r.provider !== 'gemini');
    if (!cacheValid && !this.studyReportLoading()) {
      void this.handleGenerateStudyReport();
    }
  }

  async handleGenerateStudyReport(overrides?: { model?: GeminiModelId; player?: Player; scope?: StudyScopePreset; fromDate?: string }): Promise<void> {
    const g = this.game();
    if (!g) return;
    const model = overrides?.model ?? this.studyModel();
    const player = overrides?.player ?? this.studyPlayer();
    const scope = overrides?.scope ?? this.studyScope();
    const fromDate = overrides?.fromDate ?? this.studyFromDate();
    this.studyReportLoading.set(true);
    this.studyReportError.set(null);
    this.studyChatMessages.set([]);
    this.studyChatError.set(null);
    try {
      const result = await this.gameApi.generateStudyReport(g.id, {
        player,
        model,
        blunderThreshold: this.blunderThreshold(),
        scope,
        ...(scope === 'FROM_DATE' ? { fromDate } : {}),
      });
      this.studyReport.set(result);
    } catch (err) {
      this.studyReportError.set(err instanceof Error ? err.message : 'Failed to generate Post-Match Study Report');
    } finally {
      this.studyReportLoading.set(false);
    }
  }

  handleInspectStudyMoment(ev: { moment: KeyMoment; view: 'original' | 'played' | 'best' }): void {
    this.studyMomentPreview.set(ev);
    this.studyReportOpen.set(false);
  }

  async handleAskStudyFollowUp(question: string): Promise<void> {
    const g = this.game();
    const r = this.studyReport();
    if (!g || !r?.interactionId) return;
    this.studyChatMessages.update((prev) => [...prev, { role: 'user', text: question }]);
    this.studyChatLoading.set(true);
    this.studyChatError.set(null);
    try {
      const resp = await this.gameApi.askStudyReportFollowUp(g.id, {
        interactionId: r.interactionId,
        question,
        model: this.studyModel(),
      });
      this.studyReport.update((prev) => (prev ? { ...prev, interactionId: resp.interactionId } : prev));
      this.studyChatMessages.update((prev) => [...prev, { role: 'coach', text: resp.answer, model: resp.model }]);
    } catch (err) {
      this.studyChatError.set(err instanceof Error ? err.message : 'Failed to get coach response');
    } finally {
      this.studyChatLoading.set(false);
    }
  }

  async handleSelectPoint(point: number): Promise<void> {
    const g = this.game();
    if (!g || this.loading() || this.isCpuTurn() || g.status !== 'WAITING_FOR_MOVE') return;

    const ownPoint = point >= 0 && point < 24 ? (g.currentTurn === 'WHITE' ? g.points[point] > 0 : g.points[point] < 0) : false;
    const canMoveFrom = g.legalMoves.some((m) => m.fromPoint === point);
    const pointMake = point >= 0 && point < 24 ? (g.pointMakeOptions ?? []).find((o) => o.targetPoint === point) : undefined;
    const from = this.selectedFrom();

    if (from !== null) {
      const matching = g.legalMoves.find((m) => m.fromPoint === from && m.toPoint === point);
      if (matching) {
        this.loading.set(true);
        this.error.set(null);
        try {
          const updated = await this.gameApi.makeMove(g.id, { fromPoint: from, toPoint: point }, g);
          this.selectedFrom.set(null);
          this.playMoveSound(g, updated, point);
          this.setGameAndSchedule(updated);
        } catch (err) {
          this.error.set(err instanceof Error ? err.message : 'Move failed');
        } finally {
          this.loading.set(false);
        }
        return;
      }

      const combined = (g.combinedMoveOptions ?? []).find((o) => o.fromPoint === from && o.toPoint === point);
      if (combined) {
        this.loading.set(true);
        this.error.set(null);
        try {
          const updated = await this.gameApi.makeMoveBatch(
            g.id,
            combined.moves.map((m) => ({ fromPoint: m.fromPoint, toPoint: m.toPoint })),
            g,
          );
          this.selectedFrom.set(null);
          this.playMoveSound(g, updated, point);
          this.setGameAndSchedule(updated);
        } catch (err) {
          this.error.set(err instanceof Error ? err.message : 'Move failed');
        } finally {
          this.loading.set(false);
        }
        return;
      }

      if (from === point) {
        this.selectedFrom.set(null);
        return;
      }
    }

    if (pointMake && (!ownPoint || !canMoveFrom)) {
      this.loading.set(true);
      this.error.set(null);
      try {
        const updated = await this.gameApi.makeMoveBatch(
          g.id,
          pointMake.moves.map((m) => ({ fromPoint: m.fromPoint, toPoint: m.toPoint })),
          g,
        );
        this.selectedFrom.set(null);
        this.playMoveSound(g, updated, point);
        this.setGameAndSchedule(updated);
      } catch (err) {
        this.error.set(err instanceof Error ? err.message : 'Move failed');
      } finally {
        this.loading.set(false);
      }
      return;
    }

    this.selectedFrom.set(canMoveFrom ? point : null);
  }

  handleToggleShowSuggestedMove(): void {
    const next = !this.showSuggestedMove();
    this.showSuggestedMove.set(next);
    if (!next && this.previewMode() === 'suggested') this.previewMode.set('live');
  }

  handleToggleShowCorrectMove(): void {
    const next = !this.showCorrectMove();
    this.showCorrectMove.set(next);
    if (!next && this.previewMode() === 'best') this.previewMode.set('live');
  }

  retrySuggestMove(): void {
    const g = this.game();
    if (!g) return;
    const key = `${g.id}:${g.gameNumber}:${g.currentTurn}:${g.remainingDice.join(',')}:${g.points.join(',')}:${g.whiteBar}:${g.blackBar}`;
    void this.fetchSuggestion(g.id, key);
  }

  retrySuggestDouble(): void {
    const g = this.game();
    if (!g || !g.doubleOfferedBy) return;
    const key = `${g.id}:${g.gameNumber}:${g.doubleOfferedBy}:${g.cubeValue}:${g.points.join(',')}:${g.whiteBar}:${g.blackBar}`;
    void this.fetchDoubleSuggestion(g.id, key);
  }

  retryAnalyze(): void {
    const g = this.game();
    if (!g) return;
    void this.runTurnAnalysis(g.id, this.blunderThreshold(), {
      pauseOnMistake: this.pendingRedoDecision(),
      resetSolutionVisibility: false,
    });
  }

  private setGameAndSchedule(next: GameState): void {
    this.game.set(next);
    this.scheduleBackgroundEffects();
  }

  private scheduleBackgroundEffects(): void {
    const g = this.game();
    this.clearCpuTimer();

    if (!g) return;

    // Training hints
    if (!this.trainingEnabled() || this.isCpuTurn() || g.status !== 'WAITING_FOR_MOVE') {
      this.suggestionNonce++;
      this.lastSuggestionKey = null;
      this.suggestion.set(null);
      this.suggestionLoading.set(false);
      this.suggestionError.set(null);
      this.showSuggestedMove.set(false);
      if (this.previewMode() === 'suggested') this.previewMode.set('live');
    } else {
      const posKey = `${g.id}:${g.gameNumber}:${g.currentTurn}:${g.remainingDice.join(',')}:${g.points.join(',')}:${g.whiteBar}:${g.blackBar}`;
      if (this.lastSuggestionKey !== posKey) {
        this.showSuggestedMove.set(false);
        void this.fetchSuggestion(g.id, posKey);
      }
    }

    if (!this.trainingEnabled() || this.isCpuTurn() || g.status !== 'WAITING_FOR_DOUBLE_RESPONSE' || !g.doubleOfferedBy) {
      this.doubleSuggestionNonce++;
      this.lastDoubleSuggestionKey = null;
      this.doubleSuggestion.set(null);
      this.doubleSuggestionLoading.set(false);
      this.doubleSuggestionError.set(null);
      this.showSuggestedDouble.set(false);
    } else {
      const dblKey = `${g.id}:${g.gameNumber}:${g.doubleOfferedBy}:${g.cubeValue}:${g.points.join(',')}:${g.whiteBar}:${g.blackBar}`;
      if (this.lastDoubleSuggestionKey !== dblKey) {
        this.showSuggestedDouble.set(false);
        void this.fetchDoubleSuggestion(g.id, dblKey);
      }
    }

    // Automatic CPU turn loop
    if (this.isCpuTurn() && !this.analysisLoading() && !this.pendingRedoDecision()) {
      const delayMs = g.status === 'WAITING_FOR_ROLL' || g.status === 'WAITING_FOR_DOUBLE_RESPONSE' ? 550 : 600;
      this.cpuTimerId = window.setTimeout(() => void this.runCpuStep(g), delayMs);
    }
  }

  private async runCpuStep(prevGame: GameState): Promise<void> {
    try {
      const updated = await this.gameApi.executeCpuStep(prevGame.id, {
        gameStatus: prevGame.status,
        currentTurn: prevGame.currentTurn,
        prevState: prevGame,
      });
      this.cpuRetryCount = 0;
      this.error.set(null);
      this.selectedFrom.set(null);
      if (
        prevGame.status === 'WAITING_FOR_ROLL' &&
        updated.status !== 'WAITING_FOR_DOUBLE_RESPONSE' &&
        updated.status !== 'GAME_OVER' &&
        updated.status !== 'FINISHED'
      ) {
        this.rollAnimKey.update((k) => k + 1);
        this.sound.play('diceRoll', this.soundEnabled());
      } else if (prevGame.status === 'WAITING_FOR_MOVE') {
        this.playMoveSound(prevGame, updated, null);
      }
      this.setGameAndSchedule(updated);
    } catch (err) {
      if (this.cpuRetryCount < 1) {
        this.cpuRetryCount++;
        this.cpuTimerId = window.setTimeout(async () => {
          try {
            const synced = await this.gameApi.getGame(prevGame.id);
            this.setGameAndSchedule(synced);
          } catch {
            this.scheduleBackgroundEffects();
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
      this.error.set(msg);
    }
  }

  private async fetchSuggestion(gameId: string, key: string): Promise<void> {
    const nonce = ++this.suggestionNonce;
    this.lastSuggestionKey = key;
    this.suggestionLoading.set(true);
    this.suggestionError.set(null);
    try {
      const res = await this.gameApi.suggestMove(gameId, { plies: 1 });
      if (this.suggestionNonce === nonce) this.suggestion.set(res);
    } catch (err) {
      if (this.suggestionNonce === nonce) {
        this.suggestionError.set(err instanceof Error ? err.message : 'Failed to calculate suggestion');
      }
    } finally {
      if (this.suggestionNonce === nonce) this.suggestionLoading.set(false);
    }
  }

  private async fetchDoubleSuggestion(gameId: string, key: string): Promise<void> {
    const nonce = ++this.doubleSuggestionNonce;
    this.lastDoubleSuggestionKey = key;
    this.doubleSuggestionLoading.set(true);
    this.doubleSuggestionError.set(null);
    try {
      const res = await this.gameApi.suggestDoubleResponse(gameId);
      if (this.doubleSuggestionNonce === nonce) this.doubleSuggestion.set(res);
    } catch (err) {
      if (this.doubleSuggestionNonce === nonce) {
        this.doubleSuggestionError.set(err instanceof Error ? err.message : 'Failed to calculate double hints');
      }
    } finally {
      if (this.doubleSuggestionNonce === nonce) this.doubleSuggestionLoading.set(false);
    }
  }

  private async runTurnAnalysis(
    gameId: string,
    threshold: BlunderThresholdPreset,
    options?: { pauseOnMistake?: boolean; resetSolutionVisibility?: boolean },
  ): Promise<void> {
    const pauseOnMistake = options?.pauseOnMistake ?? false;
    const nonce = ++this.analysisNonce;
    this.analysisLoading.set(true);
    this.analysisError.set(null);
    this.previewMode.set('live');
    if (options?.resetSolutionVisibility ?? true) this.showCorrectMove.set(false);
    try {
      const result = await this.gameApi.analyzeLastTurn(gameId, {
        blunderThreshold: threshold,
        plies: 1,
        includeExplanation: true,
      });
      if (this.analysisNonce !== nonce) return;
      this.analysis.set(result);
      if (pauseOnMistake) this.pendingRedoDecision.set(result.isMistake);
      const turnKey = `${result.gameId}:${result.gameNumber}:${result.turnNumber}`;
      if (!this.countedTurns.has(turnKey)) {
        this.countedTurns.add(turnKey);
        this.sessionStats.update((prev) => ({
          turnsAnalyzed: prev.turnsAnalyzed + 1,
          blunderCount: prev.blunderCount + (result.isBlunder ? 1 : 0),
          totalEquityLoss: prev.totalEquityLoss + result.equityLoss,
        }));
      }
    } catch (err) {
      if (this.analysisNonce !== nonce) return;
      if (pauseOnMistake) this.pendingRedoDecision.set(false);
      this.analysisError.set(err instanceof Error ? err.message : 'Failed to analyze move');
    } finally {
      if (this.analysisNonce === nonce) {
        this.analysisLoading.set(false);
        this.scheduleBackgroundEffects();
      }
    }
  }

  private resetAnalysisState(): void {
    this.analysisNonce++;
    this.suggestionNonce++;
    this.doubleSuggestionNonce++;
    this.lastSuggestionKey = null;
    this.lastDoubleSuggestionKey = null;
    this.analysis.set(null);
    this.analysisLoading.set(false);
    this.analysisError.set(null);
    this.suggestion.set(null);
    this.suggestionLoading.set(false);
    this.suggestionError.set(null);
    this.showSuggestedMove.set(false);
    this.doubleSuggestion.set(null);
    this.doubleSuggestionLoading.set(false);
    this.doubleSuggestionError.set(null);
    this.showSuggestedDouble.set(false);
    this.previewMode.set('live');
    this.pendingRedoDecision.set(false);
    this.showCorrectMove.set(false);
    this.studyReportOpen.set(false);
    this.studyReport.set(null);
    this.studyReportLoading.set(false);
    this.studyReportError.set(null);
    this.studyChatMessages.set([]);
    this.studyChatLoading.set(false);
    this.studyChatError.set(null);
    this.studyMomentPreview.set(null);
    this.sessionStats.set({ turnsAnalyzed: 0, blunderCount: 0, totalEquityLoss: 0 });
    this.countedTurns.clear();
  }

  private playMoveSound(prevGame: GameState, updated: GameState, targetPoint: number | null): void {
    const isBearOff =
      targetPoint === BEAR_OFF_POINT ||
      updated.whiteBorneOff > prevGame.whiteBorneOff ||
      updated.blackBorneOff > prevGame.blackBorneOff;
    const isHit = updated.whiteBar > prevGame.whiteBar || updated.blackBar > prevGame.blackBar;
    this.sound.play(isBearOff ? 'bearOff' : isHit ? 'hit' : 'move', this.soundEnabled());
  }

  private clearCpuTimer(): void {
    if (this.cpuTimerId !== undefined) {
      window.clearTimeout(this.cpuTimerId);
      this.cpuTimerId = undefined;
    }
  }

  private readStorage(key: string): string | null {
    try { return window.localStorage.getItem(key); } catch { return null; }
  }

  private writeStorage(key: string, value: string): void {
    try { window.localStorage.setItem(key, value); } catch { /* ignore */ }
  }

  private readCpuLevel(): CpuLevel {
    const s = this.readStorage(CPU_KEY);
    return s === 'BEGINNER' || s === 'INTERMEDIATE' || s === 'ADVANCED' || s === 'EXPERT' ? s : 'INTERMEDIATE';
  }

  private readMatchLength(): MatchLength {
    const n = Number(this.readStorage(MATCH_LEN_KEY));
    return n === 1 || n === 3 || n === 5 || n === 7 ? n : 3;
  }

  private readBoardTheme(): BoardThemeId {
    const s = this.readStorage(THEME_KEY);
    return s && BOARD_THEMES.some((t) => t.id === s) ? (s as BoardThemeId) : 'classic-walnut';
  }

  private readCoachingMode(): CoachingMode {
    const s = this.readStorage(COACHING_KEY);
    return s === 'OFF' || s === 'ANALYSIS' || s === 'TRAINING' ? s : 'ANALYSIS';
  }

  private readThreshold(): BlunderThresholdPreset {
    const n = Number(this.readStorage(THRESHOLD_KEY));
    return n === 0.04 || n === 0.08 || n === 0.12 ? n : 0.08;
  }
}
