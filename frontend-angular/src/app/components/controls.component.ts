import { Component, EventEmitter, Input, Output } from '@angular/core';
import { GameState, Player } from '../models/game.models';

@Component({
  selector: 'app-controls',
  standalone: true,
  template: `
    <div class="controls">
      <div class="turn-info">
        <span
          class="turn-badge"
          [class.badge-white]="game.currentTurn === 'WHITE'"
          [class.badge-black]="game.currentTurn === 'BLACK'"
        >
          {{ activeBadge }}
        </span>
        <span class="status-text">{{ statusText }}</span>
      </div>

      <div class="match-scoreboard" aria-label="Match scoreboard">
        <span class="score-meta" [title]="game.crawfordGame ? 'Crawford game' : ''">
          {{ scoreMeta }}
        </span>
        <div class="score-chips">
          <span class="score-chip"><span class="dot dot-white"></span> {{ game.whiteScore }}</span>
          <span class="score-sep">–</span>
          <span class="score-chip"><span class="dot dot-black"></span> {{ game.blackScore }}</span>
        </div>
      </div>

      <div class="action-buttons">
        @if (game.status === 'GAME_OVER') {
          <button type="button" class="btn btn-primary" (click)="nextGame.emit()" [disabled]="loading">
            Next Game
          </button>
        }
        @if (showStudyReport) {
          <button
            type="button"
            class="btn"
            [class.btn-primary]="game.status === 'FINISHED' || game.status === 'GAME_OVER'"
            (click)="openStudyReport.emit()"
            [disabled]="loading"
            title="Generate a Post-Match Study Report powered by GNU Backgammon & Gemini"
          >
            Study Report
          </button>
        }
        <button
          type="button"
          class="btn"
          (click)="openResign.emit()"
          [disabled]="loading || isCpuTurn || (game.resignOptions?.length ?? 0) === 0"
        >
          Resign
        </button>
        <button type="button" class="btn" (click)="reset.emit()" [disabled]="loading">Reset</button>
        <button type="button" class="btn" (click)="newGame.emit()" [disabled]="loading">New Match</button>
      </div>
    </div>
  `,
})
export class ControlsComponent {
  @Input({ required: true }) game!: GameState;
  @Input() loading = false;
  @Input() isCpuTurn = false;
  @Input() showStudyReport = true;

  @Output() reset = new EventEmitter<void>();
  @Output() newGame = new EventEmitter<void>();
  @Output() nextGame = new EventEmitter<void>();
  @Output() openResign = new EventEmitter<void>();
  @Output() openStudyReport = new EventEmitter<void>();

  get isOnePlayer(): boolean {
    return this.game.gameMode === 'ONE_PLAYER';
  }

  formatPlayer(player: Player): string {
    if (!this.isOnePlayer) return player === 'WHITE' ? 'White' : 'Black';
    return player === 'WHITE' ? 'White (You)' : 'Black (CPU)';
  }

  formatWinner(player: Player): string {
    if (!this.isOnePlayer) return player === 'WHITE' ? 'White Wins' : 'Black Wins';
    return player === 'WHITE' ? 'You Win' : 'CPU Wins';
  }

  get activeBadge(): string {
    if (this.game.winner) return this.formatWinner(this.game.winner);
    if (this.game.gameWinner) return this.formatWinner(this.game.gameWinner);
    if (this.game.status === 'WAITING_FOR_DOUBLE_RESPONSE' && this.game.doubleOfferedBy) {
      return `Double: ${this.formatPlayer(this.game.doubleOfferedBy)}`;
    }
    return this.formatPlayer(this.game.currentTurn);
  }

  get statusText(): string {
    if (this.isCpuTurn) {
      return this.game.status === 'WAITING_FOR_DOUBLE_RESPONSE'
        ? 'CPU deciding double…'
        : 'CPU thinking…';
    }
    switch (this.game.status) {
      case 'WAITING_FOR_ROLL':
        return 'Roll dice';
      case 'WAITING_FOR_MOVE':
        return 'Make your move';
      case 'WAITING_FOR_CONFIRM':
        return 'Confirm or undo';
      case 'WAITING_FOR_DOUBLE_RESPONSE':
        return 'Respond to double';
      case 'GAME_OVER':
        return 'Game complete';
      case 'FINISHED':
        return 'Match complete';
    }
  }

  get scoreMeta(): string {
    const base = this.game.matchLength === 1 ? '1-Pt' : `To ${this.game.matchLength} · G${this.game.gameNumber}`;
    return `${base}${this.game.crawfordGame ? ' · CR' : ''}`;
  }
}
