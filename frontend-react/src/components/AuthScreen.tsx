import React, { useState } from 'react';
import { loginUser, registerUser } from '../api/authApi';
import { AuthMode, AuthResponse } from '../types/auth';

interface AuthScreenProps {
  notice?: string | null;
  onAuthenticated: (auth: AuthResponse) => void;
}

const USERNAME_PATTERN = /^[A-Za-z0-9._-]+$/;

export const AuthScreen: React.FC<AuthScreenProps> = ({ notice, onAuthenticated }) => {
  const [mode, setMode] = useState<AuthMode>('login');
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const switchMode = (nextMode: AuthMode) => {
    setMode(nextMode);
    setError(null);
    setConfirmPassword('');
  };

  const handleSubmit = async (event: React.FormEvent) => {
    event.preventDefault();
    setError(null);

    const trimmedUsername = username.trim();
    if (!trimmedUsername) {
      setError('Please enter your username.');
      return;
    }
    if (!password) {
      setError('Please enter your password.');
      return;
    }

    if (mode === 'register') {
      if (trimmedUsername.length < 3 || trimmedUsername.length > 32) {
        setError('Username must be between 3 and 32 characters.');
        return;
      }
      if (!USERNAME_PATTERN.test(trimmedUsername)) {
        setError('Username may only contain letters, numbers, dots, underscores, and hyphens.');
        return;
      }
      if (password.length < 6) {
        setError('Password must be at least 6 characters long.');
        return;
      }
      if (password !== confirmPassword) {
        setError('Passwords do not match.');
        return;
      }
    }

    setSubmitting(true);
    try {
      const response =
        mode === 'register'
          ? await registerUser(trimmedUsername, password)
          : await loginUser(trimmedUsername, password);
      onAuthenticated(response);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Authentication failed.');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="auth-page">
      <div className="auth-card">
        <div className="auth-header">
          <h1 className="auth-title">Backgammon</h1>
          <p className="auth-subtitle">
            {mode === 'login'
              ? 'Sign in to continue to the board.'
              : 'Create an account to start playing.'}
          </p>
        </div>

        <div className="segmented-control auth-mode-toggle" role="tablist" aria-label="Authentication mode">
          <button
            type="button"
            role="tab"
            aria-selected={mode === 'login'}
            className={`segmented-btn ${mode === 'login' ? 'segmented-btn-active' : ''}`}
            onClick={() => switchMode('login')}
            disabled={submitting}
          >
            Sign In
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={mode === 'register'}
            className={`segmented-btn ${mode === 'register' ? 'segmented-btn-active' : ''}`}
            onClick={() => switchMode('register')}
            disabled={submitting}
          >
            Create Account
          </button>
        </div>

        {notice ? (
          <div className="auth-notice" role="status">
            {notice}
          </div>
        ) : null}

        {error ? (
          <div className="auth-error" role="alert">
            {error}
          </div>
        ) : null}

        <form className="auth-form" onSubmit={(e) => void handleSubmit(e)}>
          <label className="auth-field">
            <span className="auth-label">Username</span>
            <input
              type="text"
              className="auth-input"
              value={username}
              onChange={(e) => setUsername(e.target.value)}
              autoComplete="username"
              placeholder="Enter your username"
              disabled={submitting}
              autoFocus
            />
          </label>

          <label className="auth-field">
            <span className="auth-label">Password</span>
            <input
              type="password"
              className="auth-input"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              autoComplete={mode === 'register' ? 'new-password' : 'current-password'}
              placeholder={mode === 'register' ? 'At least 6 characters' : 'Enter your password'}
              disabled={submitting}
            />
          </label>

          {mode === 'register' ? (
            <label className="auth-field">
              <span className="auth-label">Confirm Password</span>
              <input
                type="password"
                className="auth-input"
                value={confirmPassword}
                onChange={(e) => setConfirmPassword(e.target.value)}
                autoComplete="new-password"
                placeholder="Re-enter your password"
                disabled={submitting}
              />
            </label>
          ) : null}

          <button type="submit" className="btn btn-primary auth-submit-btn" disabled={submitting}>
            {submitting
              ? mode === 'register'
                ? 'Creating account…'
                : 'Signing in…'
              : mode === 'register'
                ? 'Create Account'
                : 'Sign In'}
          </button>
        </form>

        <p className="auth-footer-hint">
          {mode === 'login' ? (
            <>
              New here?{' '}
              <button
                type="button"
                className="auth-link-btn"
                onClick={() => switchMode('register')}
                disabled={submitting}
              >
                Create an account
              </button>
            </>
          ) : (
            <>
              Already have an account?{' '}
              <button
                type="button"
                className="auth-link-btn"
                onClick={() => switchMode('login')}
                disabled={submitting}
              >
                Sign in
              </button>
            </>
          )}
        </p>
      </div>
    </div>
  );
};
