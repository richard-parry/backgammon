import { Component, EventEmitter, HostListener, Input, Output } from '@angular/core';
import { GameState } from '../models/game.models';

@Component({
  selector: 'app-resign-modal',
  standalone: true,
  template: `
    @if (open && game) {
      <div
        class="modal-backdrop"
        role="dialog"
        aria-modal="true"
        aria-labelledby="resign-modal-title"
        (click)="onBackdropClick($event)"
      >
        <div class="modal-card">
          <div class="modal-header">
            <h2 id="resign-modal-title">Resign Game</h2>
            <p class="modal-subtitle">
              {{ resignLabel }} resigning to {{ opponentLabel }}. Choose how many points to concede
              (Score: W {{ game.whiteScore }} – B {{ game.blackScore }}, Match to {{ game.matchLength }}, Cube {{ game.cubeValue }}×).
            </p>
          </div>

          @if (rejectionMessage) {
            <div class="resign-rejection-notice" role="alert">
              <strong>{{ rejectionMessage }}</strong>
              <span>Offer more points or cancel to continue playing.</span>
            </div>
          }

          <div class="resign-options-list" role="group" aria-label="Resign point options">
            @for (opt of game.resignOptions ?? []; track opt.points) {
              <button
                type="button"
                class="btn resign-option-btn"
                [class.btn-danger]="opt.endsMatch"
                (click)="confirmResign.emit(opt.points)"
                [disabled]="loading"
              >
                <span class="resign-option-label">{{ opt.label }}</span>
                <span class="resign-option-points">
                  {{ opt.points }} {{ opt.points === 1 ? 'pt' : 'pts' }}
                </span>
              </button>
            }
          </div>

          <div class="modal-actions">
            <button type="button" class="btn" (click)="cancel.emit()" [disabled]="loading">Cancel</button>
          </div>
        </div>
      </div>
    }
  `,
})
export class ResignModalComponent {
  @Input() open = false;
  @Input() game: GameState | null = null;
  @Input() loading = false;
  @Input() rejectionMessage: string | null = null;

  @Output() cancel = new EventEmitter<void>();
  @Output() confirmResign = new EventEmitter<number>();

  get resignLabel(): string {
    if (!this.game) return '';
    if (this.game.gameMode === 'ONE_PLAYER') return 'White (You)';
    return this.game.currentTurn === 'WHITE' ? 'White' : 'Black';
  }

  get opponentLabel(): string {
    if (!this.game) return '';
    if (this.game.gameMode === 'ONE_PLAYER') return 'Black (CPU)';
    return this.game.currentTurn === 'WHITE' ? 'Black' : 'White';
  }

  @HostListener('document:keydown.escape')
  onEscape(): void {
    if (this.open && !this.loading) this.cancel.emit();
  }

  onBackdropClick(event: MouseEvent): void {
    if (event.target === event.currentTarget && !this.loading) this.cancel.emit();
  }
}
