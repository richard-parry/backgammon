import React, { useEffect } from 'react';
import { GameState } from '../types/game';

interface ResignModalProps {
  open: boolean;
  game: GameState;
  loading?: boolean;
  rejectionMessage?: string | null;
  onCancel: () => void;
  onConfirmResign: (points: number) => void;
}

export const ResignModal: React.FC<ResignModalProps> = ({
  open,
  game,
  loading = false,
  rejectionMessage = null,
  onCancel,
  onConfirmResign,
}) => {
  useEffect(() => {
    if (!open) return;
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape' && !loading) {
        onCancel();
      }
    };
    document.addEventListener('keydown', handleKeyDown);
    return () => document.removeEventListener('keydown', handleKeyDown);
  }, [open, loading, onCancel]);

  if (!open) {
    return null;
  }

  const resignOptions = game.resignOptions ?? [];
  const resigningPlayer = game.gameMode === 'ONE_PLAYER' ? 'WHITE' : game.currentTurn;
  const resignLabel =
    game.gameMode === 'ONE_PLAYER'
      ? 'White (You)'
      : resigningPlayer === 'WHITE'
        ? 'White'
        : 'Black';
  const opponentLabel =
    game.gameMode === 'ONE_PLAYER'
      ? 'Black (CPU)'
      : resigningPlayer === 'WHITE'
        ? 'Black'
        : 'White';

  return (
    <div
      className="modal-backdrop"
      role="dialog"
      aria-modal="true"
      aria-labelledby="resign-modal-title"
      onClick={(e) => {
        if (e.target === e.currentTarget && !loading) {
          onCancel();
        }
      }}
    >
      <div className="modal-card">
        <div className="modal-header">
          <h2 id="resign-modal-title">Resign Game</h2>
          <p className="modal-subtitle">
            {resignLabel} resigning to {opponentLabel}. Choose how many points to concede (Score: W {game.whiteScore} – B {game.blackScore}, Match to {game.matchLength}, Cube {game.cubeValue}×).
          </p>
        </div>

        {rejectionMessage ? (
          <div className="resign-rejection-notice" role="alert">
            <strong>{rejectionMessage}</strong>
            <span>Offer more points or cancel to continue playing.</span>
          </div>
        ) : null}

        <div className="resign-options-list" role="group" aria-label="Resign point options">
          {resignOptions.map((opt) => (
            <button
              key={opt.points}
              type="button"
              className={`btn resign-option-btn ${opt.endsMatch ? 'btn-danger' : ''}`}
              onClick={() => onConfirmResign(opt.points)}
              disabled={loading}
            >
              <span className="resign-option-label">{opt.label}</span>
              <span className="resign-option-points">
                {opt.points} {opt.points === 1 ? 'pt' : 'pts'}
              </span>
            </button>
          ))}
        </div>

        <div className="modal-actions">
          <button type="button" className="btn" onClick={onCancel} disabled={loading}>
            Cancel
          </button>
        </div>
      </div>
    </div>
  );
};
