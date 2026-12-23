import { Component, EventEmitter, HostListener, Input, OnChanges, Output, SimpleChanges } from '@angular/core';
import {
  CPU_LEVEL_OPTIONS,
  CpuLevel,
  CreateGameRequest,
  GameMode,
  MATCH_LENGTH_OPTIONS,
  MatchLength,
} from '../models/game.models';

@Component({
  selector: 'app-new-match-modal',
  standalone: true,
  template: `
    @if (open) {
      <div
        class="modal-backdrop"
        role="dialog"
        aria-modal="true"
        aria-labelledby="new-match-modal-title"
        (click)="onBackdropClick($event)"
      >
        <form class="modal-card" (submit)="onSubmit($event)">
          <div class="modal-header">
            <h2 id="new-match-modal-title">Start New Match</h2>
            <p class="modal-subtitle">
              Choose players, match level, and match length. Match length is locked once play starts.
            </p>
          </div>

          <div class="option-block">
            <span class="option-title">Players</span>
            <div class="segmented-control" role="group" aria-label="New match player mode">
              <button
                type="button"
                class="segmented-btn"
                [class.segmented-btn-active]="gameMode === 'ONE_PLAYER'"
                (click)="gameMode = 'ONE_PLAYER'"
              >
                1 Player
              </button>
              <button
                type="button"
                class="segmented-btn"
                [class.segmented-btn-active]="gameMode === 'TWO_PLAYER'"
                (click)="gameMode = 'TWO_PLAYER'"
              >
                2 Players
              </button>
            </div>
          </div>

          <div class="option-block">
            <span class="option-title">Match Length</span>
            <div class="match-length-grid" role="group" aria-label="New match length">
              @for (length of matchLengthOptions; track length) {
                <button
                  type="button"
                  class="level-btn"
                  [class.level-btn-active]="matchLength === length"
                  (click)="matchLength = length"
                >
                  {{ length === 1 ? '1 pt' : length + ' pts' }}
                </button>
              }
            </div>
            <span class="option-description">
              Default from Options: {{ defaultMatchLength === 1 ? '1 pt' : defaultMatchLength + ' pts' }}.
            </span>
          </div>

          <div class="option-block" [class.option-muted]="gameMode === 'TWO_PLAYER'">
            <div class="option-header-inline">
              <span class="option-title">Match Level (CPU Difficulty)</span>
              @if (gameMode === 'TWO_PLAYER') {
                <span class="option-badge">1 Player mode</span>
              }
            </div>
            <div class="cpu-level-grid" role="group" aria-label="New match CPU level">
              @for (option of cpuLevelOptions; track option.value) {
                <button
                  type="button"
                  class="level-btn"
                  [class.level-btn-active]="cpuLevel === option.value"
                  (click)="cpuLevel = option.value"
                >
                  {{ option.label }}
                </button>
              }
            </div>
            <span class="option-description">{{ selectedLevelDescription }}</span>
          </div>

          <div class="modal-actions">
            <button type="button" class="btn" (click)="cancel.emit()" [disabled]="loading">Cancel</button>
            <button type="submit" class="btn btn-primary" [disabled]="loading">Start Match</button>
          </div>
        </form>
      </div>
    }
  `,
})
export class NewMatchModalComponent implements OnChanges {
  @Input() open = false;
  @Input() initialGameMode: GameMode = 'TWO_PLAYER';
  @Input() initialCpuLevel: CpuLevel = 'INTERMEDIATE';
  @Input() defaultMatchLength: MatchLength = 3;
  @Input() loading = false;

  @Output() cancel = new EventEmitter<void>();
  @Output() startMatch = new EventEmitter<CreateGameRequest & { matchLength: MatchLength }>();

  readonly cpuLevelOptions = CPU_LEVEL_OPTIONS;
  readonly matchLengthOptions = MATCH_LENGTH_OPTIONS;

  gameMode: GameMode = 'TWO_PLAYER';
  cpuLevel: CpuLevel = 'INTERMEDIATE';
  matchLength: MatchLength = 3;

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['open'] && this.open) {
      this.gameMode = this.initialGameMode;
      this.cpuLevel = this.initialCpuLevel;
      this.matchLength = this.defaultMatchLength;
    }
  }

  get selectedLevelDescription(): string {
    return (
      CPU_LEVEL_OPTIONS.find((opt) => opt.value === this.cpuLevel)?.description ??
      CPU_LEVEL_OPTIONS[1].description
    );
  }

  @HostListener('document:keydown.escape')
  onEscape(): void {
    if (this.open && !this.loading) this.cancel.emit();
  }

  onBackdropClick(event: MouseEvent): void {
    if (event.target === event.currentTarget && !this.loading) {
      this.cancel.emit();
    }
  }

  onSubmit(event: Event): void {
    event.preventDefault();
    this.startMatch.emit({
      gameMode: this.gameMode,
      cpuLevel: this.cpuLevel,
      matchLength: this.matchLength,
    });
  }
}
