import { Component, EventEmitter, Input, Output, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthMode, AuthResponse } from '../models/auth.models';
import { AuthApiService } from '../services/auth-api.service';

const USERNAME_PATTERN = /^[A-Za-z0-9._-]+$/;

@Component({
  selector: 'app-auth-screen',
  standalone: true,
  imports: [FormsModule],
  template: `
    <div class="auth-page">
      <div class="auth-card">
        <div class="auth-header">
          <h1 class="auth-title">Backgammon</h1>
          <p class="auth-subtitle">
            {{ mode() === 'login' ? 'Sign in to continue to the board.' : 'Create an account to start playing.' }}
          </p>
        </div>

        <div class="segmented-control auth-mode-toggle" role="tablist" aria-label="Authentication mode">
          <button
            type="button"
            role="tab"
            [attr.aria-selected]="mode() === 'login'"
            class="segmented-btn"
            [class.segmented-btn-active]="mode() === 'login'"
            (click)="switchMode('login')"
            [disabled]="submitting()"
          >
            Sign In
          </button>
          <button
            type="button"
            role="tab"
            [attr.aria-selected]="mode() === 'register'"
            class="segmented-btn"
            [class.segmented-btn-active]="mode() === 'register'"
            (click)="switchMode('register')"
            [disabled]="submitting()"
          >
            Create Account
          </button>
        </div>

        @if (notice) {
          <div class="auth-notice" role="status">{{ notice }}</div>
        }

        @if (error()) {
          <div class="auth-error" role="alert">{{ error() }}</div>
        }

        <form class="auth-form" (ngSubmit)="handleSubmit()">
          <label class="auth-field">
            <span class="auth-label">Username</span>
            <input
              type="text"
              name="username"
              class="auth-input"
              [(ngModel)]="username"
              autocomplete="username"
              placeholder="Enter your username"
              [disabled]="submitting()"
              autofocus
            />
          </label>

          <label class="auth-field">
            <span class="auth-label">Password</span>
            <input
              type="password"
              name="password"
              class="auth-input"
              [(ngModel)]="password"
              [attr.autocomplete]="mode() === 'register' ? 'new-password' : 'current-password'"
              [placeholder]="mode() === 'register' ? 'At least 6 characters' : 'Enter your password'"
              [disabled]="submitting()"
            />
          </label>

          @if (mode() === 'register') {
            <label class="auth-field">
              <span class="auth-label">Confirm Password</span>
              <input
                type="password"
                name="confirmPassword"
                class="auth-input"
                [(ngModel)]="confirmPassword"
                autocomplete="new-password"
                placeholder="Re-enter your password"
                [disabled]="submitting()"
              />
            </label>
          }

          <button type="submit" class="btn btn-primary auth-submit-btn" [disabled]="submitting()">
            @if (submitting()) {
              {{ mode() === 'register' ? 'Creating account…' : 'Signing in…' }}
            } @else {
              {{ mode() === 'register' ? 'Create Account' : 'Sign In' }}
            }
          </button>
        </form>

        <p class="auth-footer-hint">
          @if (mode() === 'login') {
            New here?
            <button type="button" class="auth-link-btn" (click)="switchMode('register')" [disabled]="submitting()">
              Create an account
            </button>
          } @else {
            Already have an account?
            <button type="button" class="auth-link-btn" (click)="switchMode('login')" [disabled]="submitting()">
              Sign in
            </button>
          }
        </p>
      </div>
    </div>
  `,
})
export class AuthScreenComponent {
  @Input() notice: string | null = null;
  @Output() authenticated = new EventEmitter<AuthResponse>();

  private readonly authApi = inject(AuthApiService);

  readonly mode = signal<AuthMode>('login');
  readonly submitting = signal(false);
  readonly error = signal<string | null>(null);

  username = '';
  password = '';
  confirmPassword = '';

  switchMode(nextMode: AuthMode): void {
    this.mode.set(nextMode);
    this.error.set(null);
    this.confirmPassword = '';
  }

  async handleSubmit(): Promise<void> {
    this.error.set(null);
    const trimmed = this.username.trim();
    if (!trimmed) {
      this.error.set('Please enter your username.');
      return;
    }
    if (!this.password) {
      this.error.set('Please enter your password.');
      return;
    }
    if (this.mode() === 'register') {
      if (trimmed.length < 3 || trimmed.length > 32) {
        this.error.set('Username must be between 3 and 32 characters.');
        return;
      }
      if (!USERNAME_PATTERN.test(trimmed)) {
        this.error.set('Username may only contain letters, numbers, dots, underscores, and hyphens.');
        return;
      }
      if (this.password.length < 6) {
        this.error.set('Password must be at least 6 characters long.');
        return;
      }
      if (this.password !== this.confirmPassword) {
        this.error.set('Passwords do not match.');
        return;
      }
    }

    this.submitting.set(true);
    try {
      const response =
        this.mode() === 'register'
          ? await this.authApi.registerUser(trimmed, this.password)
          : await this.authApi.loginUser(trimmed, this.password);
      this.authenticated.emit(response);
    } catch (err) {
      this.error.set(err instanceof Error ? err.message : 'Authentication failed.');
    } finally {
      this.submitting.set(false);
    }
  }
}
