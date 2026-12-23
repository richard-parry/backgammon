import { Injectable } from '@angular/core';
import { AuthResponse, AuthUser } from '../models/auth.models';

const AUTH_API_BASE = '/api/auth';
const AUTH_TOKEN_STORAGE_KEY = 'backgammon.authToken';
const AUTH_TIMEOUT_MS = 10000;

export class AuthApiError extends Error {
  readonly status?: number;

  constructor(message: string, status?: number) {
    super(message);
    this.name = 'AuthApiError';
    this.status = status;
  }
}

@Injectable({ providedIn: 'root' })
export class AuthApiService {
  private unauthorizedHandler: (() => void) | null = null;

  setUnauthorizedHandler(handler: (() => void) | null): void {
    this.unauthorizedHandler = handler;
  }

  notifyUnauthorized(): void {
    this.clearStoredAuthToken();
    this.unauthorizedHandler?.();
  }

  getStoredAuthToken(): string | null {
    try {
      const token = window.localStorage.getItem(AUTH_TOKEN_STORAGE_KEY);
      return token && token.trim().length > 0 ? token : null;
    } catch {
      return null;
    }
  }

  setStoredAuthToken(token: string): void {
    try {
      window.localStorage.setItem(AUTH_TOKEN_STORAGE_KEY, token);
    } catch {
      // ignore storage errors
    }
  }

  clearStoredAuthToken(): void {
    try {
      window.localStorage.removeItem(AUTH_TOKEN_STORAGE_KEY);
    } catch {
      // ignore storage errors
    }
  }

  async registerUser(username: string, password: string): Promise<AuthResponse> {
    const result = await this.authFetchJson<AuthResponse>('/register', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ username, password }),
    });
    this.setStoredAuthToken(result.token);
    return result;
  }

  async loginUser(username: string, password: string): Promise<AuthResponse> {
    const result = await this.authFetchJson<AuthResponse>('/login', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ username, password }),
    });
    this.setStoredAuthToken(result.token);
    return result;
  }

  async fetchCurrentUser(token: string): Promise<AuthUser> {
    return this.authFetchJson<AuthUser>('/me', {
      method: 'GET',
      headers: {
        Authorization: `Bearer ${token}`,
      },
    });
  }

  async logoutUser(token?: string | null): Promise<void> {
    const activeToken = token ?? this.getStoredAuthToken();
    this.clearStoredAuthToken();
    if (!activeToken) {
      return;
    }
    const controller = new AbortController();
    const timeoutId = window.setTimeout(() => controller.abort(), 3000);
    try {
      await fetch(`${AUTH_API_BASE}/logout`, {
        method: 'POST',
        headers: { Authorization: `Bearer ${activeToken}` },
        signal: controller.signal,
      });
    } catch {
      // Best-effort stateless logout
    } finally {
      window.clearTimeout(timeoutId);
    }
  }

  private async parseErrorMessage(response: Response): Promise<string> {
    try {
      const text = await response.text();
      if (!text) return `Authentication request failed (${response.status})`;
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

  private async authFetchJson<T>(path: string, init: RequestInit): Promise<T> {
    const controller = new AbortController();
    const timeoutId = window.setTimeout(() => controller.abort(), AUTH_TIMEOUT_MS);
    try {
      const response = await fetch(`${AUTH_API_BASE}${path}`, {
        ...init,
        signal: controller.signal,
      });
      if (!response.ok) {
        const message = await this.parseErrorMessage(response);
        throw new AuthApiError(message, response.status);
      }
      return (await response.json()) as T;
    } catch (err) {
      if (err instanceof AuthApiError) throw err;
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
}
