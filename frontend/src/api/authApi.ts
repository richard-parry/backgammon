import { AuthResponse, AuthUser } from '../types/auth';

const AUTH_API_ORIGIN =
  import.meta.env.VITE_AUTH_API_ORIGIN !== undefined
    ? import.meta.env.VITE_AUTH_API_ORIGIN
    : import.meta.env.DEV &&
        typeof window !== 'undefined' &&
        window.location.port === '5173'
      ? `${window.location.protocol}//${window.location.hostname}:8081`
      : '';

const AUTH_API_BASE = `${AUTH_API_ORIGIN}/api/auth`;
const AUTH_TOKEN_STORAGE_KEY = 'backgammon.authToken';
const AUTH_TIMEOUT_MS = 10000;

type UnauthorizedHandler = () => void;

let unauthorizedHandler: UnauthorizedHandler | null = null;

export class AuthApiError extends Error {
  readonly status?: number;

  constructor(message: string, status?: number) {
    super(message);
    this.name = 'AuthApiError';
    this.status = status;
  }
}

export function setUnauthorizedHandler(handler: UnauthorizedHandler | null): void {
  unauthorizedHandler = handler;
}

export function notifyUnauthorized(): void {
  clearStoredAuthToken();
  unauthorizedHandler?.();
}

export function getStoredAuthToken(): string | null {
  try {
    const token = window.localStorage.getItem(AUTH_TOKEN_STORAGE_KEY);
    return token && token.trim().length > 0 ? token : null;
  } catch {
    return null;
  }
}

export function setStoredAuthToken(token: string): void {
  try {
    window.localStorage.setItem(AUTH_TOKEN_STORAGE_KEY, token);
  } catch {
    // ignore storage errors
  }
}

export function clearStoredAuthToken(): void {
  try {
    window.localStorage.removeItem(AUTH_TOKEN_STORAGE_KEY);
  } catch {
    // ignore storage errors
  }
}

async function parseErrorMessage(response: Response): Promise<string> {
  try {
    const text = await response.text();
    if (!text) {
      return `Authentication request failed (${response.status})`;
    }
    try {
      const parsed = JSON.parse(text) as { error?: string };
      return parsed.error || text.slice(0, 200);
    } catch {
      return text.slice(0, 200);
    }
  } catch {
    return `Authentication request failed (${response.status})`;
  }
}

async function authFetchJson<T>(
  path: string,
  init: RequestInit,
): Promise<T> {
  const controller = new AbortController();
  const timeoutId = window.setTimeout(() => controller.abort(), AUTH_TIMEOUT_MS);
  try {
    const response = await fetch(`${AUTH_API_BASE}${path}`, {
      ...init,
      signal: controller.signal,
    });
    if (!response.ok) {
      const message = await parseErrorMessage(response);
      throw new AuthApiError(message, response.status);
    }
    return (await response.json()) as T;
  } catch (err) {
    if (err instanceof AuthApiError) {
      throw err;
    }
    if (err instanceof DOMException && err.name === 'AbortError') {
      throw new AuthApiError('Authentication service request timed out.');
    }
    throw new AuthApiError(
      err instanceof Error ? err.message : 'Unable to reach authentication service.',
    );
  } finally {
    window.clearTimeout(timeoutId);
  }
}

export async function registerUser(
  username: string,
  password: string,
): Promise<AuthResponse> {
  const result = await authFetchJson<AuthResponse>('/register', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password }),
  });
  setStoredAuthToken(result.token);
  return result;
}

export async function loginUser(
  username: string,
  password: string,
): Promise<AuthResponse> {
  const result = await authFetchJson<AuthResponse>('/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password }),
  });
  setStoredAuthToken(result.token);
  return result;
}

export async function fetchCurrentUser(token: string): Promise<AuthUser> {
  return authFetchJson<AuthUser>('/me', {
    method: 'GET',
    headers: {
      Authorization: `Bearer ${token}`,
    },
  });
}

export async function logoutUser(token?: string | null): Promise<void> {
  const activeToken = token ?? getStoredAuthToken();
  clearStoredAuthToken();
  if (!activeToken) {
    return;
  }
  const controller = new AbortController();
  const timeoutId = window.setTimeout(() => controller.abort(), 3000);
  try {
    await fetch(`${AUTH_API_BASE}/logout`, {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${activeToken}`,
      },
      signal: controller.signal,
    });
  } catch {
    // Best-effort stateless logout; local token is already cleared.
  } finally {
    window.clearTimeout(timeoutId);
  }
}
