import { Component, ElementRef, EventEmitter, HostListener, Input, Output, inject, signal } from '@angular/core';
import {
  BLUNDER_THRESHOLD_OPTIONS,
  BOARD_THEMES,
  BlunderThresholdPreset,
  BoardThemeId,
  CPU_LEVEL_OPTIONS,
  CoachingMode,
  CpuLevel,
  GameMode,
  MATCH_LENGTH_OPTIONS,
  MatchLength,
} from '../models/game.models';

@Component({
  selector: 'app-options-menu',
  standalone: true,
  template: `
    <div class="options-menu">
      <button
        type="button"
        class="btn options-trigger"
        (click)="open.set(!open())"
        [attr.aria-expanded]="open()"
        aria-haspopup="menu"
      >
        Options
      </button>

      @if (open()) {
        <div class="options-dropdown" role="menu">
          <div class="options-heading">Options</div>

          <div class="option-block">
            <span class="option-title">Players</span>
            <div class="segmented-control" role="group" aria-label="Player mode">
              <button
                type="button"
                class="segmented-btn"
                [class.segmented-btn-active]="gameMode === 'ONE_PLAYER'"
                (click)="gameModeChange.emit('ONE_PLAYER')"
                [disabled]="disabled"
              >
                1 Player
              </button>
              <button
                type="button"
                class="segmented-btn"
                [class.segmented-btn-active]="gameMode === 'TWO_PLAYER'"
                (click)="gameModeChange.emit('TWO_PLAYER')"
                [disabled]="disabled"
              >
                2 Players
              </button>
            </div>
            <span class="option-description">
              {{ gameMode === 'ONE_PLAYER' ? 'You play White; CPU plays Black.' : 'Local pass-and-play for two players.' }}
            </span>
          </div>

          <div class="options-divider"></div>

          <div class="option-block">
            <div class="option-header-inline">
              <span class="option-title">Default Match Length</span>
              @if (matchStarted) {
                <span class="option-badge">
                  Active locked: {{ activeMatchLength === 1 ? '1 pt' : activeMatchLength + ' pts' }}
                </span>
              }
            </div>
            <div class="match-length-grid" role="group" aria-label="Default match length">
              @for (length of matchLengthOptions; track length) {
                <button
                  type="button"
                  class="level-btn"
                  [class.level-btn-active]="matchLength === length"
                  (click)="matchLengthChange.emit(length)"
                  [disabled]="disabled"
                >
                  {{ length === 1 ? '1 pt' : length + ' pts' }}
                </button>
              }
            </div>
            <span class="option-description">
              {{
                matchStarted
                  ? 'Default for new matches. Active match length cannot be changed once started.'
                  : 'Default points to win when starting a new match (cube active for 3, 5, 7).'
              }}
            </span>
          </div>

          <div class="options-divider"></div>

          <div class="option-block" [class.option-muted]="gameMode === 'TWO_PLAYER'">
            <div class="option-header-inline">
              <span class="option-title">CPU Level</span>
              @if (gameMode === 'TWO_PLAYER') {
                <span class="option-badge">Active in 1 Player mode</span>
              }
            </div>
            <div class="cpu-level-grid" role="group" aria-label="CPU difficulty level">
              @for (option of cpuLevelOptions; track option.value) {
                <button
                  type="button"
                  class="level-btn"
                  [class.level-btn-active]="cpuLevel === option.value"
                  (click)="cpuLevelChange.emit(option.value)"
                  [disabled]="disabled"
                >
                  {{ option.label }}
                </button>
              }
            </div>
            <span class="option-description">{{ selectedLevelDescription }}</span>
          </div>

          <div class="options-divider"></div>

          <div class="option-block">
            <span class="option-title">Board Colour</span>
            <div class="board-theme-grid" role="group" aria-label="Board colour">
              @for (theme of boardThemes; track theme.id) {
                <button
                  type="button"
                  class="theme-swatch-btn"
                  [class.theme-swatch-active]="boardTheme === theme.id"
                  (click)="boardThemeChange.emit(theme.id)"
                  [title]="theme.name"
                >
                  <span
                    class="theme-swatch-preview"
                    [style.backgroundColor]="theme.felt"
                    [style.borderColor]="theme.frame"
                    aria-hidden="true"
                  >
                    <span class="swatch-point swatch-point-dark" [style.backgroundColor]="theme.pointDark"></span>
                    <span class="swatch-point swatch-point-light" [style.backgroundColor]="theme.pointLight"></span>
                  </span>
                  <span class="theme-swatch-name">{{ theme.name }}</span>
                </button>
              }
            </div>
          </div>

          <div class="options-divider"></div>

          <label class="option-row">
            <div class="option-text">
              <span class="option-title">Sound Effects</span>
              <span class="option-description">Dice roll, movement, hits &amp; bearing off</span>
            </div>
            <button
              type="button"
              role="switch"
              [attr.aria-checked]="soundEnabled"
              aria-label="Toggle sound effects"
              class="toggle-switch"
              [class.toggle-on]="soundEnabled"
              (click)="toggleSound.emit()"
            >
              <span class="toggle-thumb"></span>
            </button>
          </label>

          <div class="options-divider"></div>

          <div class="option-block">
            <span class="option-title">Coaching Mode</span>
            <div class="segmented-control" role="group" aria-label="Coaching mode">
              @for (entry of coachingOptions; track entry.value) {
                <button
                  type="button"
                  class="segmented-btn"
                  [class.segmented-btn-active]="coachingMode === entry.value"
                  (click)="coachingModeChange.emit(entry.value)"
                >
                  {{ entry.label }}
                </button>
              }
            </div>
            <span class="option-description">{{ coachingDescription }}</span>
          </div>

          @if (coachingMode !== 'OFF') {
            <div class="option-block" style="margin-top: 0.65rem;">
              <span class="option-title">Blunder Sensitivity</span>
              <div class="segmented-control" role="group" aria-label="Blunder sensitivity">
                @for (opt of blunderThresholdOptions; track opt.value) {
                  <button
                    type="button"
                    class="segmented-btn"
                    [class.segmented-btn-active]="blunderThreshold === opt.value"
                    (click)="blunderThresholdChange.emit(opt.value)"
                  >
                    {{ opt.label }}
                  </button>
                }
              </div>
            </div>
          }

          @if (hasGameActions) {
            <div class="options-divider"></div>
            <div class="option-block">
              <span class="option-title">Match Export &amp; Study</span>
              <button
                type="button"
                class="btn btn-primary"
                (click)="openStudyReport.emit(); open.set(false)"
                [disabled]="disabled"
              >
                Post-Match Study Report
              </button>
              <button
                type="button"
                class="btn"
                (click)="exportMat.emit(); open.set(false)"
                [disabled]="disabled"
              >
                Export Jellyfish .mat
              </button>
              <span class="option-description">
                Generate a Gemini AI study report or download the Jellyfish .mat transcript.
              </span>
            </div>
          }
        </div>
      }
    </div>
  `,
})
export class OptionsMenuComponent {
  private readonly elementRef = inject(ElementRef<HTMLElement>);

  @Input() soundEnabled = true;
  @Input() boardTheme: BoardThemeId = 'classic-walnut';
  @Input() coachingMode: CoachingMode = 'ANALYSIS';
  @Input() blunderThreshold: BlunderThresholdPreset = 0.08;
  @Input() gameMode: GameMode = 'TWO_PLAYER';
  @Input() cpuLevel: CpuLevel = 'INTERMEDIATE';
  @Input() matchLength: MatchLength = 3;
  @Input() activeMatchLength: MatchLength = 3;
  @Input() matchStarted = false;
  @Input() hasGameActions = false;
  @Input() disabled = false;

  @Output() toggleSound = new EventEmitter<void>();
  @Output() boardThemeChange = new EventEmitter<BoardThemeId>();
  @Output() coachingModeChange = new EventEmitter<CoachingMode>();
  @Output() blunderThresholdChange = new EventEmitter<BlunderThresholdPreset>();
  @Output() gameModeChange = new EventEmitter<GameMode>();
  @Output() cpuLevelChange = new EventEmitter<CpuLevel>();
  @Output() matchLengthChange = new EventEmitter<MatchLength>();
  @Output() exportMat = new EventEmitter<void>();
  @Output() openStudyReport = new EventEmitter<void>();

  readonly open = signal(false);
  readonly boardThemes = BOARD_THEMES;
  readonly cpuLevelOptions = CPU_LEVEL_OPTIONS;
  readonly matchLengthOptions = MATCH_LENGTH_OPTIONS;
  readonly blunderThresholdOptions = BLUNDER_THRESHOLD_OPTIONS;
  readonly coachingOptions: { value: CoachingMode; label: string }[] = [
    { value: 'OFF', label: 'Off' },
    { value: 'ANALYSIS', label: 'Analysis' },
    { value: 'TRAINING', label: 'Training' },
  ];

  get selectedLevelDescription(): string {
    return (
      CPU_LEVEL_OPTIONS.find((opt) => opt.value === this.cpuLevel)?.description ??
      CPU_LEVEL_OPTIONS[1].description
    );
  }

  get coachingDescription(): string {
    if (this.coachingMode === 'TRAINING') {
      return 'Training — offers hints on what to think about before you play, with an optional toggle to reveal the suggested move.';
    }
    if (this.coachingMode === 'ANALYSIS') {
      return 'Analysis — checks confirmed moves for mistakes with redo option.';
    }
    return 'Off — play continuously without coaching or move checks.';
  }

  @HostListener('document:mousedown', ['$event'])
  onDocumentClick(event: MouseEvent): void {
    if (this.open() && !this.elementRef.nativeElement.contains(event.target as Node)) {
      this.open.set(false);
    }
  }

  @HostListener('document:keydown.escape')
  onEscape(): void {
    if (this.open()) this.open.set(false);
  }
}
