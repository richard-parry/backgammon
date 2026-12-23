import {
  getStoredAuthToken,
  notifyUnauthorized,
} from './authApi';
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
} from '../types/game';

const API_ORIGIN =
  import.meta.env.VITE_API_ORIGIN !== undefined
    ? import.meta.env.VITE_API_ORIGIN
    : import.meta.env.DEV &&
        typeof window !== 'undefined' &&
        window.location.port === '5173'
      ? `${window.location.protocol}//${window.location.hostname}:8080`
      : '';

const API_BASE = `${API_ORIGIN}/api/games`;
const MATCHES_API_BASE = `${API_ORIGIN}/api/matches`;
const CLIENT_LOGS_URL = `${API_ORIGIN}/api/client-logs`;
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

function withAuthHeaders(headers?: HeadersInit): Headers {
  const next = new Headers(headers);
  const token = getStoredAuthToken();
  if (token) {
    next.set('Authorization', `Bearer ${token}`);
  }
  return next;
}

async function fetchGameRaw(id: string): Promise<GameState | null> {
  const controller = new AbortController();
  const timeoutId = window.setTimeout(() => controller.abort(), SYNC_TIMEOUT_MS);
  try {
    const response = await fetch(`${API_BASE}/${id}`, {
      method: 'GET',
      headers: withAuthHeaders(),
      signal: controller.signal,
    });
    if (response.status === 401) {
      notifyUnauthorized();
      return null;
    }
    if (!response.ok) {
      return null;
    }
    return (await response.json()) as GameState;
  } catch {
    return null;
  } finally {
    window.clearTimeout(timeoutId);
  }
}

export async function reportClientError(payload: ClientErrorPayload): Promise<void> {
  if (!getStoredAuthToken()) {
    return;
  }
  const controller = new AbortController();
  const timeoutId = window.setTimeout(() => controller.abort(), 4000);
  try {
    await fetch(CLIENT_LOGS_URL, {
      method: 'POST',
      headers: withAuthHeaders({ 'Content-Type': 'application/json' }),
      keepalive: true,
      signal: controller.signal,
      body: JSON.stringify({
        ...payload,
        timestamp: payload.timestamp ?? new Date().toISOString(),
      }),
    });
  } catch {
    // Best-effort diagnostics only; never throw or recurse
  } finally {
    window.clearTimeout(timeoutId);
  }
}

async function apiFetch(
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
      headers: withAuthHeaders(init.headers),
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
            if (parsed.error) {
              message = parsed.error;
            } else {
              message = `Request failed (${response.status}): ${rawBody.slice(0, 200)}`;
            }
          } catch {
            message = `Request failed (${response.status}): ${rawBody.slice(0, 200)}`;
          }
        }
      } catch {
        // ignore body read failures
      }

      const apiErr = new ApiError(message, {
        status: response.status,
        method,
        url,
        durationMs,
        rawBody: rawBody ? rawBody.slice(0, 1000) : undefined,
      });

      if (response.status === 401) {
        notifyUnauthorized();
        throw apiErr;
      }

      console.error('[Backgammon API Error]', {
        action: context.action,
        gameId: context.gameId,
        method,
        url,
        status: response.status,
        durationMs,
        message,
        rawBody: rawBody.slice(0, 500),
      });

      void reportClientError({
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
    if (err instanceof ApiError) {
      throw err;
    }

    const durationMs = Math.round(performance.now() - start);
    const isAbort = err instanceof DOMException && err.name === 'AbortError';

    // Handle dropped keep-alive sockets safely without ever duplicating a mutation
    if (!isAbort && attempt === 0) {
      await sleep(RETRY_DELAY_MS);
      if (context.gameId && context.prevState) {
        const synced = await fetchGameRaw(context.gameId);
        if (synced) {
          if (stateFingerprint(synced) !== stateFingerprint(context.prevState)) {
            console.warn(
              `[Backgammon API] ${context.action} dropped after server applied update; recovered via sync.`,
            );
            return synced;
          }
          console.warn(
            `[Backgammon API] ${context.action} failed before reaching server; retrying once.`,
          );
          return apiFetch(url, init, context, 1);
        }
      } else if (method === 'GET') {
        console.warn(`[Backgammon API] GET ${url} failed transiently; retrying once.`);
        return apiFetch(url, init, context, 1);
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

    console.error('[Backgammon API Error]', {
      action: context.action,
      gameId: context.gameId,
      method,
      url,
      durationMs,
      errorName,
      errorMessage,
      attempt,
      err,
    });

    void reportClientError({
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

export async function createGame(request?: CreateGameRequest): Promise<GameState> {
  return apiFetch(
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

export async function getGame(id: string): Promise<GameState> {
  return apiFetch(`${API_BASE}/${id}`, { method: 'GET' }, { action: 'getGame', gameId: id });
}

export async function updateGameSettings(
  id: string,
  settings: GameSettingsRequest,
  prevState?: GameState,
): Promise<GameState> {
  return apiFetch(
    `${API_BASE}/${id}/settings`,
    {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(settings),
    },
    { action: 'updateGameSettings', gameId: id, prevState },
  );
}

export async function rollDice(id: string, prevState?: GameState): Promise<GameState> {
  return apiFetch(
    `${API_BASE}/${id}/roll`,
    { method: 'POST' },
    { action: 'rollDice', gameId: id, prevState },
  );
}

export async function makeMove(
  id: string,
  move: MoveRequest,
  prevState?: GameState,
): Promise<GameState> {
  return apiFetch(
    `${API_BASE}/${id}/move`,
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(move),
    },
    { action: 'makeMove', gameId: id, prevState },
  );
}

export async function makeMoveBatch(
  id: string,
  moves: MoveRequest[],
  prevState?: GameState,
): Promise<GameState> {
  const body: MoveBatchRequest = { moves };
  return apiFetch(
    `${API_BASE}/${id}/move-batch`,
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    },
    { action: 'makeMoveBatch', gameId: id, prevState },
  );
}

export async function undoMove(id: string, prevState?: GameState): Promise<GameState> {
  return apiFetch(
    `${API_BASE}/${id}/undo`,
    { method: 'POST' },
    { action: 'undoMove', gameId: id, prevState },
  );
}

export async function confirmTurn(id: string, prevState?: GameState): Promise<GameState> {
  return apiFetch(
    `${API_BASE}/${id}/confirm`,
    { method: 'POST' },
    { action: 'confirmTurn', gameId: id, prevState },
  );
}

export async function redoLastTurn(id: string, prevState?: GameState): Promise<GameState> {
  return apiFetch(
    `${API_BASE}/${id}/redo-turn`,
    { method: 'POST' },
    { action: 'redoLastTurn', gameId: id, prevState },
  );
}

export async function offerDouble(id: string, prevState?: GameState): Promise<GameState> {
  return apiFetch(
    `${API_BASE}/${id}/double`,
    { method: 'POST' },
    { action: 'offerDouble', gameId: id, prevState },
  );
}

export async function respondToDouble(
  id: string,
  accept: boolean,
  prevState?: GameState,
): Promise<GameState> {
  const body: DoubleResponseRequest = { accept };
  return apiFetch(
    `${API_BASE}/${id}/double/respond`,
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    },
    { action: 'respondToDouble', gameId: id, prevState },
  );
}

export async function startNextGame(id: string, prevState?: GameState): Promise<GameState> {
  return apiFetch(
    `${API_BASE}/${id}/next-game`,
    { method: 'POST' },
    { action: 'startNextGame', gameId: id, prevState },
  );
}

export async function executeCpuStep(
  id: string,
  meta?: { gameStatus?: string; currentTurn?: string; prevState?: GameState },
): Promise<GameState> {
  return apiFetch(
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

export async function executeCpuTurn(id: string, prevState?: GameState): Promise<GameState> {
  return apiFetch(
    `${API_BASE}/${id}/cpu-turn`,
    { method: 'POST' },
    { action: 'executeCpuTurn', gameId: id, prevState },
  );
}

export async function resetGame(id: string, prevState?: GameState): Promise<GameState> {
  return apiFetch(
    `${API_BASE}/${id}/reset`,
    { method: 'POST' },
    { action: 'resetGame', gameId: id, prevState },
  );
}

export async function resignGame(
  id: string,
  points: number,
  prevState?: GameState,
): Promise<GameState> {
  const body: ResignRequest = { points };
  return apiFetch(
    `${API_BASE}/${id}/resign`,
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    },
    { action: 'resignGame', gameId: id, prevState },
  );
}

export async function exportMatchMat(
  id: string,
): Promise<{ filename: string; content: string }> {
  const url = `${API_BASE}/${id}/export/mat`;
  const start = performance.now();
  const controller = new AbortController();
  const timeoutId = window.setTimeout(() => controller.abort(), REQUEST_TIMEOUT_MS);
  try {
    const response = await fetch(url, {
      method: 'GET',
      headers: withAuthHeaders(),
      signal: controller.signal,
    });
    const durationMs = Math.round(performance.now() - start);
    if (!response.ok) {
      let message = `Request failed (${response.status})`;
      try {
        const text = await response.text();
        if (text) {
          message = text.slice(0, 200);
        }
      } catch {
        // ignore read error
      }
      if (response.status === 401) {
        notifyUnauthorized();
      }
      throw new ApiError(message, { status: response.status, method: 'GET', url, durationMs });
    }
    const disposition = response.headers.get('Content-Disposition') ?? '';
    const match = /filename="?([^";]+)"?/i.exec(disposition);
    const filename = match?.[1] ?? `backgammon-${id.slice(0, 8)}.mat`;
    const content = await response.text();
    return { filename, content };
  } finally {
    window.clearTimeout(timeoutId);
  }
}

async function analysisFetchJson<T>(
  url: string,
  init: RequestInit,
  _action: string,
  _gameId: string,
  timeoutMs = 30000,
): Promise<T> {
  const method = (init.method ?? 'POST').toUpperCase();
  const start = performance.now();
  const controller = new AbortController();
  const timeoutId = window.setTimeout(() => controller.abort(), timeoutMs);
  try {
    const response = await fetch(url, {
      ...init,
      headers: withAuthHeaders(init.headers),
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
        // ignore body read failures
      }
      if (response.status === 401) {
        notifyUnauthorized();
      }
      throw new ApiError(message, { status: response.status, method, url, durationMs });
    }
    return (await response.json()) as T;
  } finally {
    window.clearTimeout(timeoutId);
  }
}

export async function analyzeLastTurn(
  id: string,
  request?: AnalyzeTurnRequest,
): Promise<MoveAnalysisResponse> {
  return analysisFetchJson<MoveAnalysisResponse>(
    `${API_BASE}/${id}/analyze`,
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(request ?? {}),
    },
    'analyzeLastTurn',
    id,
  );
}

export async function explainLastTurn(
  id: string,
  request?: AnalyzeTurnRequest,
): Promise<ExplanationResult> {
  return analysisFetchJson<ExplanationResult>(
    `${API_BASE}/${id}/explain`,
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(request ?? {}),
    },
    'explainLastTurn',
    id,
  );
}

export async function suggestMove(
  id: string,
  request?: AnalyzeTurnRequest,
): Promise<MoveSuggestionResponse> {
  return analysisFetchJson<MoveSuggestionResponse>(
    `${API_BASE}/${id}/suggest`,
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(request ?? {}),
    },
    'suggestMove',
    id,
  );
}

export async function suggestDoubleResponse(id: string): Promise<DoubleSuggestionResponse> {
  return analysisFetchJson<DoubleSuggestionResponse>(
    `${API_BASE}/${id}/suggest-double`,
    {
      method: 'POST',
    },
    'suggestDoubleResponse',
    id,
  );
}

export async function getGeminiStatus(): Promise<GeminiStatusResponse> {
  return analysisFetchJson<GeminiStatusResponse>(
    `${API_BASE}/gemini/status`,
    {
      method: 'GET',
    },
    'getGeminiStatus',
    'global',
    10000,
  );
}

export async function generateStudyReport(
  id: string,
  request?: StudyReportRequest,
): Promise<MatchStudyReportResponse> {
  return analysisFetchJson<MatchStudyReportResponse>(
    `${API_BASE}/${id}/study-report`,
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(request ?? {}),
    },
    'generateStudyReport',
    id,
    300000,
  );
}

export async function askStudyReportFollowUp(
  id: string,
  request: StudyFollowUpRequest,
): Promise<StudyFollowUpResponse> {
  return analysisFetchJson<StudyFollowUpResponse>(
    `${API_BASE}/${id}/study-report/ask`,
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(request),
    },
    'askStudyReportFollowUp',
    id,
    90000,
  );
}

export async function listMatchHistory(params?: {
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
  return analysisFetchJson<MatchSummaryDto[]>(
    `${MATCHES_API_BASE}${query ? `?${query}` : ''}`,
    { method: 'GET' },
    'listMatchHistory',
    'history',
    15000,
  );
}

export async function listMatchHistoryPage(params?: {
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
  return analysisFetchJson<MatchHistoryPageDto>(
    `${MATCHES_API_BASE}/page${query ? `?${query}` : ''}`,
    { method: 'GET' },
    'listMatchHistoryPage',
    'history',
    15000,
  );
}

export async function toggleMatchStar(
  matchId: string,
  starred?: boolean,
): Promise<MatchSummaryDto> {
  return analysisFetchJson<MatchSummaryDto>(
    `${MATCHES_API_BASE}/${matchId}/star`,
    {
      method: 'PATCH',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(starred !== undefined ? { starred } : {}),
    },
    'toggleMatchStar',
    matchId,
    10000,
  );
}

export async function exportHistoricalMatchMat(
  matchId: string,
): Promise<{ filename: string; content: string }> {
  const url = `${MATCHES_API_BASE}/${matchId}/export/mat`;
  const start = performance.now();
  const controller = new AbortController();
  const timeoutId = window.setTimeout(() => controller.abort(), REQUEST_TIMEOUT_MS);
  try {
    const response = await fetch(url, {
      method: 'GET',
      headers: withAuthHeaders(),
      signal: controller.signal,
    });
    const durationMs = Math.round(performance.now() - start);
    if (!response.ok) {
      let message = `Request failed (${response.status})`;
      try {
        const text = await response.text();
        if (text) {
          message = text.slice(0, 200);
        }
      } catch {
        // ignore
      }
      if (response.status === 401) {
        notifyUnauthorized();
      }
      throw new ApiError(message, { status: response.status, method: 'GET', url, durationMs });
    }
    const disposition = response.headers.get('Content-Disposition') ?? '';
    const match = /filename="?([^";]+)"?/i.exec(disposition);
    const filename = match?.[1] ?? `backgammon-${matchId.slice(0, 8)}.mat`;
    const content = await response.text();
    return { filename, content };
  } finally {
    window.clearTimeout(timeoutId);
  }
}

export async function getFullMatchAnalysis(
  matchId: string,
  plies = 0,
): Promise<FullMatchAnalysisResponse> {
  return analysisFetchJson<FullMatchAnalysisResponse>(
    `${MATCHES_API_BASE}/${matchId}/analysis?plies=${plies}`,
    { method: 'GET' },
    'getFullMatchAnalysis',
    matchId,
    120000,
  );
}

export async function getMatchTurnDetail(
  matchId: string,
  gameNumber: number,
  eventIndex: number,
  options?: { plies?: number; includeExplanation?: boolean },
): Promise<AnalyzedMoveEntry> {
  const plies = options?.plies ?? 1;
  const includeExplanation = options?.includeExplanation ?? true;
  const qs = new URLSearchParams({
    gameNumber: String(gameNumber),
    eventIndex: String(eventIndex),
    plies: String(plies),
    includeExplanation: String(includeExplanation),
  });
  return analysisFetchJson<AnalyzedMoveEntry>(
    `${MATCHES_API_BASE}/${matchId}/analysis/turn?${qs.toString()}`,
    { method: 'GET' },
    'getMatchTurnDetail',
    matchId,
    45000,
  );
}
