import { Injectable, inject } from '@angular/core';
import {
  AnalyzedMoveEntry,
  AnalyzeTurnRequest,
  CreateGameRequest,
  DoubleResponseRequest,
  DoubleSuggestionResponse,
  ExplanationResult,
  FullMatchAnalysisResponse,
  GameSettingsRequest,
  GameState,
  GameStatus,
  GeminiStatusResponse,
  MatchHistoryPageDto,
  MatchStudyReportResponse,
  MatchSummaryDto,
  MoveAnalysisResponse,
  MoveBatchRequest,
  MoveRequest,
  MoveSuggestionResponse,
  ResignRequest,
  StudyFollowUpRequest,
  StudyFollowUpResponse,
  StudyReportRequest,
} from '../models/game.models';
import { AuthApiService } from './auth-api.service';

const API_BASE = '/api/games';
const MATCHES_API_BASE = '/api/matches';
const CLIENT_LOGS_URL = '/api/client-logs';
const REQUEST_TIMEOUT_MS = 15000;
const SYNC_TIMEOUT_MS = 6000;
const RETRY_DELAY_MS = 120;

export interface ApiRequestContext {
  action: string;
  gameId?: string;
  gameStatus?: string;
  currentTurn?: string;
  prevState?: GameState;
}

export interface ClientErrorPayload {
  gameId?: string;
  action: string;
  method?: string;
  url?: string;
  status?: number;
  errorName?: string;
  errorMessage: string;
  stack?: string;
  durationMs?: number;
  gameStatus?: string;
  currentTurn?: string;
  timestamp?: string;
}

export class ApiError extends Error {
  readonly status?: number;
  readonly method: string;
  readonly url: string;
  readonly durationMs: number;
  readonly rawBody?: string;

  constructor(
    message: string,
    details: {
      status?: number;
      method: string;
      url: string;
      durationMs: number;
      rawBody?: string;
    },
  ) {
    super(message);
    this.name = 'ApiError';
    this.status = details.status;
    this.method = details.method;
    this.url = details.url;
    this.durationMs = details.durationMs;
    this.rawBody = details.rawBody;
  }
}

function stateFingerprint(state: GameState): string {
  return JSON.stringify([
    state.status,
    state.currentTurn,
    state.gameNumber,
    state.whiteScore,
    state.blackScore,
    state.cubeValue,
    state.cubeOwner,
    state.doubleOfferedBy,
    state.whiteBar,
    state.blackBar,
    state.whiteBorneOff,
    state.blackBorneOff,
    state.dice,
    state.remainingDice,
    state.points,
    state.gameMode,
    state.cpuLevel,
    state.matchLength,
    state.canUndo,
    state.canConfirm,
  ]);
}

function sleep(ms: number): Promise<void> {
  return new Promise((resolve) => window.setTimeout(resolve, ms));
}

@Injectable({ providedIn: 'root' })
export class GameApiService {
  private readonly authApi = inject(AuthApiService);

  private withAuthHeaders(headers?: HeadersInit): Headers {
    const next = new Headers(headers);
    const token = this.authApi.getStoredAuthToken();
    if (token) {
      next.set('Authorization', `Bearer ${token}`);
    }
    return next;
  }

  private async fetchGameRaw(id: string): Promise<GameState | null> {
    const controller = new AbortController();
    const timeoutId = window.setTimeout(() => controller.abort(), SYNC_TIMEOUT_MS);
    try {
      const response = await fetch(`${API_BASE}/${id}`, {
        method: 'GET',
        headers: this.withAuthHeaders(),
        signal: controller.signal,
      });
      if (response.status === 401) {
        this.authApi.notifyUnauthorized();
        return null;
      }
      if (!response.ok) return null;
      return (await response.json()) as GameState;
    } catch {
      return null;
    } finally {
      window.clearTimeout(timeoutId);
    }
  }

  async reportClientError(payload: ClientErrorPayload): Promise<void> {
    if (!this.authApi.getStoredAuthToken()) return;
    const controller = new AbortController();
    const timeoutId = window.setTimeout(() => controller.abort(), 4000);
    try {
      await fetch(CLIENT_LOGS_URL, {
        method: 'POST',
        headers: this.withAuthHeaders({ 'Content-Type': 'application/json' }),
        keepalive: true,
        signal: controller.signal,
        body: JSON.stringify({
          ...payload,
          timestamp: payload.timestamp ?? new Date().toISOString(),
        }),
      });
    } catch {
      // Best effort
    } finally {
      window.clearTimeout(timeoutId);
    }
  }

  private async apiFetch(
    url: string,
    init: RequestInit,
    context: ApiRequestContext,
    attempt = 0,
  ): Promise<GameState> {
    const method = (init.method ?? 'GET').toUpperCase();
    const gameStatus = context.gameStatus ?? context.prevState?.status;
    const currentTurn = context.currentTurn ?? context.prevState?.currentTurn;
    const start = performance.now();
    const controller = new AbortController();
    const timeoutId = window.setTimeout(() => controller.abort(), REQUEST_TIMEOUT_MS);

    try {
      const response = await fetch(url, {
        ...init,
        headers: this.withAuthHeaders(init.headers),
        signal: controller.signal,
      });
      const durationMs = Math.round(performance.now() - start);

      if (!response.ok) {
        let rawBody = '';
        let message = `Request failed (${response.status})`;
        try {
          rawBody = await response.text();
          if (rawBody) {
            try {
              const parsed = JSON.parse(rawBody) as { error?: string };
              message = parsed.error || `Request failed (${response.status}): ${rawBody.slice(0, 200)}`;
            } catch {
              message = `Request failed (${response.status}): ${rawBody.slice(0, 200)}`;
            }
          }
        } catch {
          // ignore
        }

        const apiErr = new ApiError(message, {
          status: response.status,
          method,
          url,
          durationMs,
          rawBody: rawBody ? rawBody.slice(0, 1000) : undefined,
        });

        if (response.status === 401) {
          this.authApi.notifyUnauthorized();
          throw apiErr;
        }

        void this.reportClientError({
          gameId: context.gameId,
          action: context.action,
          method,
          url,
          status: response.status,
          errorName: apiErr.name,
          errorMessage: message,
          stack: rawBody ? `Response body: ${rawBody.slice(0, 1000)}` : apiErr.stack,
          durationMs,
          gameStatus,
          currentTurn,
        });
        throw apiErr;
      }

      return (await response.json()) as GameState;
    } catch (err) {
      if (err instanceof ApiError) throw err;
      const durationMs = Math.round(performance.now() - start);
      const isAbort = err instanceof DOMException && err.name === 'AbortError';

      if (!isAbort && attempt === 0) {
        await sleep(RETRY_DELAY_MS);
        if (context.gameId && context.prevState) {
          const synced = await this.fetchGameRaw(context.gameId);
          if (synced) {
            if (stateFingerprint(synced) !== stateFingerprint(context.prevState)) {
              return synced;
            }
            return this.apiFetch(url, init, context, 1);
          }
        } else if (method === 'GET') {
          return this.apiFetch(url, init, context, 1);
        }
      }

      const errorName = isAbort
        ? 'TimeoutError'
        : err instanceof Error
          ? err.name
          : 'NetworkError';
      const errorMessage = isAbort
        ? `Request timed out after ${REQUEST_TIMEOUT_MS}ms (${method} ${url})`
        : err instanceof Error
          ? err.message
          : String(err);

      void this.reportClientError({
        gameId: context.gameId,
        action: context.action,
        method,
        url,
        errorName,
        errorMessage,
        stack: err instanceof Error ? err.stack : undefined,
        durationMs,
        gameStatus,
        currentTurn,
      });

      throw new ApiError(errorMessage, { method, url, durationMs });
    } finally {
      window.clearTimeout(timeoutId);
    }
  }

  private async analysisFetchJson<T>(
    url: string,
    init: RequestInit,
    timeoutMs = 30000,
  ): Promise<T> {
    const method = (init.method ?? 'POST').toUpperCase();
    const start = performance.now();
    const controller = new AbortController();
    const timeoutId = window.setTimeout(() => controller.abort(), timeoutMs);
    try {
      const response = await fetch(url, {
        ...init,
        headers: this.withAuthHeaders(init.headers),
        signal: controller.signal,
      });
      const durationMs = Math.round(performance.now() - start);
      if (!response.ok) {
        let message = `Request failed (${response.status})`;
        try {
          const text = await response.text();
          if (text) {
            try {
              const parsed = JSON.parse(text) as { error?: string };
              message = parsed.error || text.slice(0, 200);
            } catch {
              message = text.slice(0, 200);
            }
          }
        } catch {
          // ignore
        }
        if (response.status === 401) this.authApi.notifyUnauthorized();
        throw new ApiError(message, { status: response.status, method, url, durationMs });
      }
      return (await response.json()) as T;
    } finally {
      window.clearTimeout(timeoutId);
    }
  }

  private async downloadTextWithFilename(
    url: string,
    fallbackPrefix: string,
    id: string,
  ): Promise<{ filename: string; content: string }> {
    const start = performance.now();
    const controller = new AbortController();
    const timeoutId = window.setTimeout(() => controller.abort(), REQUEST_TIMEOUT_MS);
    try {
      const response = await fetch(url, {
        method: 'GET',
        headers: this.withAuthHeaders(),
        signal: controller.signal,
      });
      const durationMs = Math.round(performance.now() - start);
      if (!response.ok) {
        if (response.status === 401) this.authApi.notifyUnauthorized();
        throw new ApiError(`Request failed (${response.status})`, {
          status: response.status,
          method: 'GET',
          url,
          durationMs,
        });
      }
      const disposition = response.headers.get('Content-Disposition') ?? '';
      const match = /filename="?([^";]+)"?/i.exec(disposition);
      const filename = match?.[1] ?? `${fallbackPrefix}-${id.slice(0, 8)}.mat`;
      return { filename, content: await response.text() };
    } finally {
      window.clearTimeout(timeoutId);
    }
  }

  createGame(request?: CreateGameRequest): Promise<GameState> {
    return this.apiFetch(
      API_BASE,
      request
        ? {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify(request),
          }
        : { method: 'POST' },
      { action: 'createGame' },
    );
  }

  getGame(id: string): Promise<GameState> {
    return this.apiFetch(`${API_BASE}/${id}`, { method: 'GET' }, { action: 'getGame', gameId: id });
  }

  updateGameSettings(id: string, settings: GameSettingsRequest, prevState?: GameState): Promise<GameState> {
    return this.apiFetch(
      `${API_BASE}/${id}/settings`,
      {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(settings),
      },
      { action: 'updateGameSettings', gameId: id, prevState },
    );
  }

  rollDice(id: string, prevState?: GameState): Promise<GameState> {
    return this.apiFetch(`${API_BASE}/${id}/roll`, { method: 'POST' }, { action: 'rollDice', gameId: id, prevState });
  }

  makeMove(id: string, move: MoveRequest, prevState?: GameState): Promise<GameState> {
    return this.apiFetch(
      `${API_BASE}/${id}/move`,
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(move),
      },
      { action: 'makeMove', gameId: id, prevState },
    );
  }

  makeMoveBatch(id: string, moves: MoveRequest[], prevState?: GameState): Promise<GameState> {
    const body: MoveBatchRequest = { moves };
    return this.apiFetch(
      `${API_BASE}/${id}/move-batch`,
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(body),
      },
      { action: 'makeMoveBatch', gameId: id, prevState },
    );
  }

  undoMove(id: string, prevState?: GameState): Promise<GameState> {
    return this.apiFetch(`${API_BASE}/${id}/undo`, { method: 'POST' }, { action: 'undoMove', gameId: id, prevState });
  }

  confirmTurn(id: string, prevState?: GameState): Promise<GameState> {
    return this.apiFetch(`${API_BASE}/${id}/confirm`, { method: 'POST' }, { action: 'confirmTurn', gameId: id, prevState });
  }

  redoLastTurn(id: string, prevState?: GameState): Promise<GameState> {
    return this.apiFetch(`${API_BASE}/${id}/redo-turn`, { method: 'POST' }, { action: 'redoLastTurn', gameId: id, prevState });
  }

  offerDouble(id: string, prevState?: GameState): Promise<GameState> {
    return this.apiFetch(`${API_BASE}/${id}/double`, { method: 'POST' }, { action: 'offerDouble', gameId: id, prevState });
  }

  respondToDouble(id: string, accept: boolean, prevState?: GameState): Promise<GameState> {
    const body: DoubleResponseRequest = { accept };
    return this.apiFetch(
      `${API_BASE}/${id}/double/respond`,
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(body),
      },
      { action: 'respondToDouble', gameId: id, prevState },
    );
  }

  startNextGame(id: string, prevState?: GameState): Promise<GameState> {
    return this.apiFetch(`${API_BASE}/${id}/next-game`, { method: 'POST' }, { action: 'startNextGame', gameId: id, prevState });
  }

  executeCpuStep(id: string, meta?: { gameStatus?: string; currentTurn?: string; prevState?: GameState }): Promise<GameState> {
    return this.apiFetch(
      `${API_BASE}/${id}/cpu-step`,
      { method: 'POST' },
      {
        action: 'executeCpuStep',
        gameId: id,
        gameStatus: meta?.gameStatus,
        currentTurn: meta?.currentTurn,
        prevState: meta?.prevState,
      },
    );
  }

  executeCpuTurn(id: string, prevState?: GameState): Promise<GameState> {
    return this.apiFetch(`${API_BASE}/${id}/cpu-turn`, { method: 'POST' }, { action: 'executeCpuTurn', gameId: id, prevState });
  }

  resetGame(id: string, prevState?: GameState): Promise<GameState> {
    return this.apiFetch(`${API_BASE}/${id}/reset`, { method: 'POST' }, { action: 'resetGame', gameId: id, prevState });
  }

  resignGame(id: string, points: number, prevState?: GameState): Promise<GameState> {
    const body: ResignRequest = { points };
    return this.apiFetch(
      `${API_BASE}/${id}/resign`,
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(body),
      },
      { action: 'resignGame', gameId: id, prevState },
    );
  }

  exportMatchMat(id: string): Promise<{ filename: string; content: string }> {
    return this.downloadTextWithFilename(`${API_BASE}/${id}/export/mat`, 'backgammon', id);
  }

  analyzeLastTurn(id: string, request?: AnalyzeTurnRequest): Promise<MoveAnalysisResponse> {
    return this.analysisFetchJson<MoveAnalysisResponse>(`${API_BASE}/${id}/analyze`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(request ?? {}),
    });
  }

  explainLastTurn(id: string, request?: AnalyzeTurnRequest): Promise<ExplanationResult> {
    return this.analysisFetchJson<ExplanationResult>(`${API_BASE}/${id}/explain`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(request ?? {}),
    });
  }

  suggestMove(id: string, request?: AnalyzeTurnRequest): Promise<MoveSuggestionResponse> {
    return this.analysisFetchJson<MoveSuggestionResponse>(`${API_BASE}/${id}/suggest`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(request ?? {}),
    });
  }

  suggestDoubleResponse(id: string): Promise<DoubleSuggestionResponse> {
    return this.analysisFetchJson<DoubleSuggestionResponse>(`${API_BASE}/${id}/suggest-double`, {
      method: 'POST',
    });
  }

  getGeminiStatus(): Promise<GeminiStatusResponse> {
    return this.analysisFetchJson<GeminiStatusResponse>(`${API_BASE}/gemini/status`, { method: 'GET' }, 10000);
  }

  generateStudyReport(id: string, request?: StudyReportRequest): Promise<MatchStudyReportResponse> {
    return this.analysisFetchJson<MatchStudyReportResponse>(
      `${API_BASE}/${id}/study-report`,
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(request ?? {}),
      },
      300000,
    );
  }

  askStudyReportFollowUp(id: string, request: StudyFollowUpRequest): Promise<StudyFollowUpResponse> {
    return this.analysisFetchJson<StudyFollowUpResponse>(
      `${API_BASE}/${id}/study-report/ask`,
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(request),
      },
      90000,
    );
  }

  listMatchHistory(params?: {
    matchLength?: number;
    status?: GameStatus;
    starred?: boolean;
    hasMoves?: boolean;
  }): Promise<MatchSummaryDto[]> {
    const qs = new URLSearchParams();
    if (params?.matchLength !== undefined) qs.set('matchLength', String(params.matchLength));
    if (params?.status) qs.set('status', params.status);
    if (params?.starred !== undefined) qs.set('starred', String(params.starred));
    if (params?.hasMoves !== undefined) qs.set('hasMoves', String(params.hasMoves));
    const query = qs.toString();
    return this.analysisFetchJson<MatchSummaryDto[]>(`${MATCHES_API_BASE}${query ? `?${query}` : ''}`, { method: 'GET' }, 15000);
  }

  listMatchHistoryPage(params?: {
    page?: number;
    size?: number;
    matchLength?: number;
    status?: GameStatus;
    starred?: boolean;
    source?: string;
    hasMoves?: boolean;
  }): Promise<MatchHistoryPageDto> {
    const qs = new URLSearchParams();
    if (params?.page !== undefined) qs.set('page', String(params.page));
    if (params?.size !== undefined) qs.set('size', String(params.size));
    if (params?.matchLength !== undefined) qs.set('matchLength', String(params.matchLength));
    if (params?.status) qs.set('status', params.status);
    if (params?.starred !== undefined) qs.set('starred', String(params.starred));
    if (params?.source) qs.set('source', params.source);
    if (params?.hasMoves !== undefined) qs.set('hasMoves', String(params.hasMoves));
    const query = qs.toString();
    return this.analysisFetchJson<MatchHistoryPageDto>(`${MATCHES_API_BASE}/page${query ? `?${query}` : ''}`, { method: 'GET' }, 15000);
  }

  toggleMatchStar(matchId: string, starred?: boolean): Promise<MatchSummaryDto> {
    return this.analysisFetchJson<MatchSummaryDto>(
      `${MATCHES_API_BASE}/${matchId}/star`,
      {
        method: 'PATCH',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(starred !== undefined ? { starred } : {}),
      },
      10000,
    );
  }

  exportHistoricalMatchMat(matchId: string): Promise<{ filename: string; content: string }> {
    return this.downloadTextWithFilename(`${MATCHES_API_BASE}/${matchId}/export/mat`, 'backgammon', matchId);
  }

  getFullMatchAnalysis(matchId: string, plies = 0): Promise<FullMatchAnalysisResponse> {
    return this.analysisFetchJson<FullMatchAnalysisResponse>(
      `${MATCHES_API_BASE}/${matchId}/analysis?plies=${plies}`,
      { method: 'GET' },
      120000,
    );
  }

  getMatchTurnDetail(
    matchId: string,
    gameNumber: number,
    eventIndex: number,
    options?: { plies?: number; includeExplanation?: boolean },
  ): Promise<AnalyzedMoveEntry> {
    const qs = new URLSearchParams({
      gameNumber: String(gameNumber),
      eventIndex: String(eventIndex),
      plies: String(options?.plies ?? 1),
      includeExplanation: String(options?.includeExplanation ?? true),
    });
    return this.analysisFetchJson<AnalyzedMoveEntry>(
      `${MATCHES_API_BASE}/${matchId}/analysis/turn?${qs.toString()}`,
      { method: 'GET' },
      45000,
    );
  }
}
