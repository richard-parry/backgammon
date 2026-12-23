import { Component, EventEmitter, Input, Output } from '@angular/core';
import {
  BAR_POINT,
  BEAR_OFF_POINT,
  BoardPreview,
  BoardTheme,
  CombinedMoveOption,
  GameState,
  MoveAnalysisResponse,
} from '../models/game.models';
import { GraphicalDiceComponent } from './graphical-dice.component';

export interface MistakePromptData {
  analysis: MoveAnalysisResponse;
  canRedoTurn: boolean;
  showCorrectMove: boolean;
}

export interface CpuOutcomeNoticeData {
  kind: 'double-refused' | 'resigned';
  wonMatch: boolean;
  gameNumber: number;
  matchLength: number;
  whiteScore: number;
  blackScore: number;
  message: string;
}

@Component({
  selector: 'app-board',
  standalone: true,
  imports: [GraphicalDiceComponent],
  template: `
    <div
      class="board-wrapper"
      [class.board-disabled]="disabled"
      [class.board-preview-mode]="isPreviewing"
      [style.--board-frame]="boardTheme.frame"
      [style.--board-bar]="boardTheme.bar"
      [style.--board-bar-selected]="boardTheme.barSelected"
      [style.--board-tray-border]="boardTheme.trayBorder"
      [style.--board-felt]="boardTheme.felt"
      [style.--point-dark]="boardTheme.pointDark"
      [style.--point-light]="boardTheme.pointLight"
    >
      @if (isPreviewing && previewLabel) {
        <div class="board-preview-banner" role="status">
          <span>Viewing Preview: <strong>{{ previewLabel }}</strong></span>
          <button type="button" class="btn preview-exit-btn" (click)="exitPreview.emit()">
            Return to Live Board
          </button>
        </div>
      }

      <div class="board">
        <!-- Left Half -->
        <div class="board-half">
          <div class="point-row">
            @for (pt of topLeftPoints; track pt) {
              <button
                type="button"
                [class]="pointClasses(pt, true)"
                (click)="onPointClick(pt)"
                [disabled]="effectiveDisabled"
                [attr.aria-label]="'Point ' + (pt + 1)"
                [title]="pointTitle(pt)"
              >
                <span class="point-number">{{ pt + 1 }}</span>
                <div class="checker-stack stack-top">
                  @for (ch of checkerItems(displayPoints[pt]); track $index) {
                    <div class="checker" [class.checker-white]="ch.white" [class.checker-black]="!ch.white">
                      @if (ch.badge) { <span class="checker-badge">{{ ch.badge }}</span> }
                    </div>
                  }
                </div>
              </button>
            }
          </div>

          @if (!isPreviewing && canDouble) {
            <div class="board-action-overlay">
              <button
                type="button"
                class="btn board-double-btn"
                (click)="doubleOffered.emit()"
                [disabled]="loading || isCpuTurn"
                [title]="'Double stakes to ' + (game.cubeValue * 2)"
              >
                Double
              </button>
            </div>
          } @else if (!isPreviewing && showDoubleResponse) {
            <div class="board-action-overlay">
              <div class="board-double-response">
                <div class="double-prompt">Double to {{ game.cubeValue * 2 }}?</div>
                <div class="double-response-actions">
                  <button type="button" class="btn btn-primary" (click)="respondDouble.emit(true)" [disabled]="loading">
                    Take
                  </button>
                  <button type="button" class="btn btn-danger" (click)="respondDouble.emit(false)" [disabled]="loading">
                    Drop
                  </button>
                </div>
              </div>
            </div>
          } @else if (showUndoLeft) {
            <div class="board-action-overlay">
              <button type="button" class="btn board-undo-btn" (click)="undo.emit()" [disabled]="loading">
                Undo
              </button>
            </div>
          } @else if (showDiceOnLeft) {
            <app-graphical-dice
              [dice]="game.dice"
              [remainingDice]="game.remainingDice"
              [diceOwner]="game.diceOwner"
              [rollAnimKey]="rollAnimKey"
              [isTurnActive]="isTurnDiceActive"
            />
          }

          <div class="point-row">
            @for (pt of bottomLeftPoints; track pt) {
              <button
                type="button"
                [class]="pointClasses(pt, false)"
                (click)="onPointClick(pt)"
                [disabled]="effectiveDisabled"
                [attr.aria-label]="'Point ' + (pt + 1)"
                [title]="pointTitle(pt)"
              >
                <span class="point-number">{{ pt + 1 }}</span>
                <div class="checker-stack stack-bottom">
                  @for (ch of checkerItems(displayPoints[pt]); track $index) {
                    <div class="checker" [class.checker-white]="ch.white" [class.checker-black]="!ch.white">
                      @if (ch.badge) { <span class="checker-badge">{{ ch.badge }}</span> }
                    </div>
                  }
                </div>
              </button>
            }
          </div>
        </div>

        <!-- Center Bar -->
        <button
          type="button"
          class="bar"
          [class.bar-selected]="!effectiveDisabled && selectedFrom === barPoint"
          [class.bar-movable]="movableSources.has(barPoint)"
          (click)="onPointClick(barPoint)"
          [disabled]="effectiveDisabled"
          aria-label="Bar"
        >
          <div class="bar-cube-slot bar-cube-top">
            @if (showCube && game.cubeOwner === 'BLACK') {
              <div class="bar-cube bar-cube-owned" [title]="'Black owns the doubling cube (' + game.cubeValue + 'x)'">
                <span class="bar-cube-value">{{ cubeDisplayValue }}</span>
                @if (game.crawfordGame) { <span class="bar-cube-crawford">CR</span> }
              </div>
            }
          </div>

          <div class="bar-section">
            <span class="bar-pip" [title]="'Black pip count: ' + blackPips">{{ blackPips }} pip</span>
            <span class="bar-count">B: {{ displayBlackBar }}</span>
            @for (ch of checkerItems(-displayBlackBar); track $index) {
              <div class="checker checker-black">
                @if (ch.badge) { <span class="checker-badge">{{ ch.badge }}</span> }
              </div>
            }
          </div>

          <div class="bar-middle">
            <div class="bar-label">BAR</div>
            @if (showCube && game.cubeOwner === null) {
              <div class="bar-cube bar-cube-centered" [title]="game.crawfordGame ? 'Crawford game — doubling disabled' : 'Doubling cube centered'">
                <span class="bar-cube-value">{{ cubeDisplayValue }}</span>
                @if (game.crawfordGame) { <span class="bar-cube-crawford">CR</span> }
              </div>
            }
          </div>

          <div class="bar-section">
            <span class="bar-count">W: {{ displayWhiteBar }}</span>
            @for (ch of checkerItems(displayWhiteBar); track $index) {
              <div class="checker checker-white">
                @if (ch.badge) { <span class="checker-badge">{{ ch.badge }}</span> }
              </div>
            }
            <span class="bar-pip" [title]="'White pip count: ' + whitePips">{{ whitePips }} pip</span>
          </div>

          <div class="bar-cube-slot bar-cube-bottom">
            @if (showCube && game.cubeOwner === 'WHITE') {
              <div class="bar-cube bar-cube-owned" [title]="'White owns the doubling cube (' + game.cubeValue + 'x)'">
                <span class="bar-cube-value">{{ cubeDisplayValue }}</span>
                @if (game.crawfordGame) { <span class="bar-cube-crawford">CR</span> }
              </div>
            }
          </div>
        </button>

        <!-- Right Half -->
        <div class="board-half">
          <div class="point-row">
            @for (pt of topRightPoints; track pt) {
              <button
                type="button"
                [class]="pointClasses(pt, true)"
                (click)="onPointClick(pt)"
                [disabled]="effectiveDisabled"
                [attr.aria-label]="'Point ' + (pt + 1)"
                [title]="pointTitle(pt)"
              >
                <span class="point-number">{{ pt + 1 }}</span>
                <div class="checker-stack stack-top">
                  @for (ch of checkerItems(displayPoints[pt]); track $index) {
                    <div class="checker" [class.checker-white]="ch.white" [class.checker-black]="!ch.white">
                      @if (ch.badge) { <span class="checker-badge">{{ ch.badge }}</span> }
                    </div>
                  }
                </div>
              </button>
            }
          </div>

          @if (showConfirm) {
            <div class="board-action-overlay">
              <button type="button" class="btn btn-primary board-confirm-btn roll-btn-pulse" (click)="confirm.emit()" [disabled]="loading">
                Confirm
              </button>
            </div>
          } @else if (!isPreviewing && canRoll) {
            <div class="board-action-overlay">
              <button type="button" class="btn btn-primary board-roll-btn roll-btn-pulse" (click)="roll.emit()" [disabled]="!canRoll">
                roll
              </button>
            </div>
          } @else if (showUndoRight) {
            <div class="board-action-overlay">
              <button type="button" class="btn board-undo-btn" (click)="undo.emit()" [disabled]="loading">
                Undo
              </button>
            </div>
          } @else if (showDiceOnRight) {
            <app-graphical-dice
              [dice]="game.dice"
              [remainingDice]="game.remainingDice"
              [diceOwner]="game.diceOwner"
              [rollAnimKey]="rollAnimKey"
              [isTurnActive]="isTurnDiceActive"
            />
          }

          <div class="point-row">
            @for (pt of bottomRightPoints; track pt) {
              <button
                type="button"
                [class]="pointClasses(pt, false)"
                (click)="onPointClick(pt)"
                [disabled]="effectiveDisabled"
                [attr.aria-label]="'Point ' + (pt + 1)"
                [title]="pointTitle(pt)"
              >
                <span class="point-number">{{ pt + 1 }}</span>
                <div class="checker-stack stack-bottom">
                  @for (ch of checkerItems(displayPoints[pt]); track $index) {
                    <div class="checker" [class.checker-white]="ch.white" [class.checker-black]="!ch.white">
                      @if (ch.badge) { <span class="checker-badge">{{ ch.badge }}</span> }
                    </div>
                  }
                </div>
              </button>
            }
          </div>
        </div>

        @if (!isPreviewing && mistakePrompt) {
          <div class="board-mistake-overlay" role="dialog" aria-label="Move mistake feedback">
            <div
              class="board-mistake-card"
              [class.mistake-card-blunder]="mistakePrompt.analysis.isBlunder"
              [class.mistake-card-mistake]="!mistakePrompt.analysis.isBlunder"
            >
              <div class="board-mistake-header">
                <span
                  class="analysis-badge"
                  [class.badge-blunder]="mistakePrompt.analysis.isBlunder"
                  [class.badge-mistake]="!mistakePrompt.analysis.isBlunder"
                >
                  {{ mistakePrompt.analysis.blunderLabel || 'Mistake' }}
                </span>
                <span class="board-mistake-meta">
                  Played <strong>{{ mistakePrompt.analysis.playedMove.notation }}</strong> ·
                  -{{ mistakePrompt.analysis.equityLoss.toFixed(3) }} eq
                </span>
              </div>

              @if (mistakeReasons.length > 0) {
                <div class="board-mistake-section">
                  <div class="board-mistake-label">Why it was incorrect</div>
                  @if (mistakeReasons.length === 1) {
                    <p class="board-mistake-reasons">{{ mistakeReasons[0] }}</p>
                  } @else {
                    <ul class="board-mistake-reasons">
                      @for (r of mistakeReasons; track $index) { <li>{{ r }}</li> }
                    </ul>
                  }
                </div>
              }

              <div class="board-mistake-section">
                <div class="board-mistake-label">Hint</div>
                <p class="board-mistake-hint">{{ mistakeHint }}</p>
                @if (mistakePrompt.showCorrectMove) {
                  <div class="board-mistake-best">
                    Best move: <strong>{{ mistakePrompt.analysis.bestMove.notation }}</strong>
                  </div>
                }
              </div>

              <div class="board-mistake-actions">
                @if (mistakePrompt.canRedoTurn) {
                  <button type="button" class="btn btn-primary" (click)="redoMove.emit()" [disabled]="loading">
                    Redo Move
                  </button>
                }
                <button type="button" class="btn" (click)="keepMove.emit()" [disabled]="loading">Keep Move</button>
                <button type="button" class="btn board-mistake-reveal-btn" (click)="toggleShowCorrectMove.emit()">
                  {{ mistakePrompt.showCorrectMove ? 'Hide Best' : 'Show Best' }}
                </button>
              </div>
            </div>
          </div>
        }

        @if (!isPreviewing && !mistakePrompt && cpuOutcomeNotice) {
          <div class="board-mistake-overlay" role="dialog" aria-label="Game outcome notification">
            <div class="board-outcome-card">
              <div class="board-mistake-header">
                <span class="analysis-badge badge-best">
                  {{ cpuOutcomeNotice.wonMatch ? 'Match Won!' : 'Game Won' }}
                </span>
                <span class="board-mistake-meta">Game {{ cpuOutcomeNotice.gameNumber }}</span>
              </div>
              <h3 class="board-outcome-title">
                {{ cpuOutcomeNotice.kind === 'double-refused' ? 'CPU Refused Your Double' : 'CPU Resigned' }}
              </h3>
              <p class="board-outcome-message">{{ cpuOutcomeNotice.message }}</p>
              <div class="board-outcome-score">
                <span class="board-outcome-score-meta">
                  {{ cpuOutcomeNotice.matchLength === 1 ? '1-Point Game' : 'Match to ' + cpuOutcomeNotice.matchLength }}
                </span>
                <div class="board-outcome-score-row">
                  <span class="board-outcome-score-item">
                    <span class="dot dot-white"></span> White (You): <strong>{{ cpuOutcomeNotice.whiteScore }}</strong>
                  </span>
                  <span class="board-outcome-score-item">
                    <span class="dot dot-black"></span> Black (CPU): <strong>{{ cpuOutcomeNotice.blackScore }}</strong>
                  </span>
                </div>
              </div>
              <div class="board-outcome-actions">
                @if (cpuOutcomeNotice.wonMatch) {
                  <button type="button" class="btn btn-primary" (click)="outcomeNewMatch.emit()" [disabled]="loading">
                    New Match
                  </button>
                } @else {
                  <button type="button" class="btn btn-primary" (click)="outcomeNextGame.emit()" [disabled]="loading">
                    Next Game
                  </button>
                }
              </div>
            </div>
          </div>
        }
      </div>

      <!-- Bear-Off Rack -->
      <button
        type="button"
        class="bear-off-tray"
        [class.bear-off-target]="canBearOff"
        (click)="onPointClick(bearOffPoint)"
        [disabled]="effectiveDisabled || !canBearOff"
      >
        <div class="rack-section">
          <div class="rack-header" title="Black borne off">
            <span class="dot dot-black"></span> {{ displayBlackBorneOff }}/15
          </div>
          <div class="rack-slot">
            @if (displayBlackBorneOff === 0) {
              <div class="rack-empty">0</div>
            } @else if (displayBlackBorneOff <= 8) {
              <div class="rack-stack">
                @for (i of range(displayBlackBorneOff); track i) {
                  <div class="rack-checker rack-checker-black"></div>
                }
              </div>
            } @else {
              <div class="rack-pile">
                @for (i of pileLayers; track i) {
                  <div class="rack-pile-layer rack-checker-black" [style.transform]="'translateY(' + (-i * 4) + 'px)'"></div>
                }
                <span class="rack-pile-count pile-count-black">{{ displayBlackBorneOff }}</span>
              </div>
            }
          </div>
        </div>

        <div class="rack-divider">
          <span class="tray-title">Bear Off</span>
          @if (canBearOff) { <span class="tray-hint">Click to bear off</span> }
        </div>

        <div class="rack-section">
          <div class="rack-slot">
            @if (displayWhiteBorneOff === 0) {
              <div class="rack-empty">0</div>
            } @else if (displayWhiteBorneOff <= 8) {
              <div class="rack-stack">
                @for (i of range(displayWhiteBorneOff); track i) {
                  <div class="rack-checker rack-checker-white"></div>
                }
              </div>
            } @else {
              <div class="rack-pile">
                @for (i of pileLayers; track i) {
                  <div class="rack-pile-layer rack-checker-white" [style.transform]="'translateY(' + (-i * 4) + 'px)'"></div>
                }
                <span class="rack-pile-count pile-count-white">{{ displayWhiteBorneOff }}</span>
              </div>
            }
          </div>
          <div class="rack-header" title="White borne off">
            <span class="dot dot-white"></span> {{ displayWhiteBorneOff }}/15
          </div>
        </div>
      </button>
    </div>
  `,
})
export class BoardComponent {
  @Input({ required: true }) game!: GameState;
  @Input({ required: true }) boardTheme!: BoardTheme;
  @Input() selectedFrom: number | null = null;
  @Input() disabled = false;
  @Input() rollAnimKey = 0;
  @Input() canRoll = false;
  @Input() canDouble = false;
  @Input() showDoubleResponse = false;
  @Input() isCpuTurn = false;
  @Input() loading = false;
  @Input() previewBoard: BoardPreview | null = null;
  @Input() previewLabel: string | null = null;
  @Input() mistakePrompt: MistakePromptData | null = null;
  @Input() cpuOutcomeNotice: CpuOutcomeNoticeData | null = null;

  @Output() selectPoint = new EventEmitter<number>();
  @Output() roll = new EventEmitter<void>();
  @Output() doubleOffered = new EventEmitter<void>();
  @Output() respondDouble = new EventEmitter<boolean>();
  @Output() undo = new EventEmitter<void>();
  @Output() confirm = new EventEmitter<void>();
  @Output() exitPreview = new EventEmitter<void>();
  @Output() redoMove = new EventEmitter<void>();
  @Output() keepMove = new EventEmitter<void>();
  @Output() toggleShowCorrectMove = new EventEmitter<void>();
  @Output() outcomeNextGame = new EventEmitter<void>();
  @Output() outcomeNewMatch = new EventEmitter<void>();

  readonly barPoint = BAR_POINT;
  readonly bearOffPoint = BEAR_OFF_POINT;
  readonly topLeftPoints = [12, 13, 14, 15, 16, 17];
  readonly topRightPoints = [18, 19, 20, 21, 22, 23];
  readonly bottomLeftPoints = [11, 10, 9, 8, 7, 6];
  readonly bottomRightPoints = [5, 4, 3, 2, 1, 0];
  readonly pileLayers = [0, 1, 2, 3, 4];

  get isPreviewing(): boolean {
    return this.previewBoard !== null;
  }

  get effectiveDisabled(): boolean {
    return this.disabled || this.isPreviewing;
  }

  get displayPoints(): number[] {
    return this.previewBoard ? this.previewBoard.points : this.game.points;
  }

  get displayWhiteBar(): number {
    return this.previewBoard ? this.previewBoard.whiteBar : this.game.whiteBar;
  }

  get displayBlackBar(): number {
    return this.previewBoard ? this.previewBoard.blackBar : this.game.blackBar;
  }

  get displayWhiteBorneOff(): number {
    return this.previewBoard ? this.previewBoard.whiteBorneOff : this.game.whiteBorneOff;
  }

  get displayBlackBorneOff(): number {
    return this.previewBoard ? this.previewBoard.blackBorneOff : this.game.blackBorneOff;
  }

  get whitePips(): number {
    let pips = this.displayWhiteBar * 25;
    for (let i = 0; i < this.displayPoints.length; i++) {
      if (this.displayPoints[i] > 0) pips += this.displayPoints[i] * (i + 1);
    }
    return pips;
  }

  get blackPips(): number {
    let pips = this.displayBlackBar * 25;
    for (let i = 0; i < this.displayPoints.length; i++) {
      if (this.displayPoints[i] < 0) pips += Math.abs(this.displayPoints[i]) * (24 - i);
    }
    return pips;
  }

  get movableSources(): Set<number> {
    if (this.effectiveDisabled) return new Set<number>();
    return new Set(this.game.legalMoves.map((m) => m.fromPoint));
  }

  get targetDestinations(): Set<number> {
    if (this.effectiveDisabled || this.selectedFrom === null) return new Set<number>();
    return new Set(
      this.game.legalMoves.filter((m) => m.fromPoint === this.selectedFrom).map((m) => m.toPoint),
    );
  }

  get combinedTargets(): Map<number, CombinedMoveOption> {
    const map = new Map<number, CombinedMoveOption>();
    if (this.effectiveDisabled || this.selectedFrom === null) return map;
    const singles = this.targetDestinations;
    for (const opt of this.game.combinedMoveOptions ?? []) {
      if (opt.fromPoint === this.selectedFrom && !singles.has(opt.toPoint)) {
        map.set(opt.toPoint, opt);
      }
    }
    return map;
  }

  get doubleMakeTargets(): Set<number> {
    const set = new Set<number>();
    if (this.effectiveDisabled || this.selectedFrom !== null || this.game.status !== 'WAITING_FOR_MOVE') {
      return set;
    }
    const movable = this.movableSources;
    for (const opt of this.game.pointMakeOptions ?? []) {
      const val = this.displayPoints[opt.targetPoint];
      const own = this.game.currentTurn === 'WHITE' ? val > 0 : val < 0;
      if (!own || !movable.has(opt.targetPoint)) {
        set.add(opt.targetPoint);
      }
    }
    return set;
  }

  get canBearOff(): boolean {
    return this.targetDestinations.has(BEAR_OFF_POINT) || this.combinedTargets.has(BEAR_OFF_POINT);
  }

  get showUndo(): boolean {
    return !this.effectiveDisabled && !this.isCpuTurn && this.game.canUndo;
  }

  get showConfirm(): boolean {
    return !this.effectiveDisabled && !this.isCpuTurn && this.game.canConfirm;
  }

  get showUndoLeft(): boolean {
    return this.showUndo && (this.showConfirm || this.game.diceOwner !== 'BLACK');
  }

  get showUndoRight(): boolean {
    return this.showUndo && !this.showConfirm && this.game.diceOwner === 'BLACK';
  }

  get showLeftOverlay(): boolean {
    return !this.isPreviewing && (this.canDouble || this.showDoubleResponse || this.showUndoLeft);
  }

  get showRightOverlay(): boolean {
    return !this.isPreviewing && (this.canRoll || this.showConfirm || this.showUndoRight);
  }

  get showDiceOnLeft(): boolean {
    return !this.isPreviewing && this.game.dice.length > 0 && this.game.diceOwner === 'BLACK' && !this.showLeftOverlay;
  }

  get showDiceOnRight(): boolean {
    return (
      !this.isPreviewing &&
      this.game.dice.length > 0 &&
      (this.game.diceOwner === 'WHITE' || this.game.diceOwner === null) &&
      !this.showRightOverlay
    );
  }

  get isTurnDiceActive(): boolean {
    return this.game.status === 'WAITING_FOR_MOVE';
  }

  get showCube(): boolean {
    return this.game.matchLength > 1;
  }

  get cubeDisplayValue(): string {
    return this.game.cubeValue === 1 ? '1×' : String(this.game.cubeValue);
  }

  get mistakeReasons(): string[] {
    const exp = this.mistakePrompt?.analysis.explanation;
    if (!exp) return [];
    if (exp.reasons?.length) return exp.reasons.slice(0, 2);
    if (exp.simple) {
      const items = [exp.simple.threat, exp.simple.board, exp.simple.race].filter(
        (s) => s && s !== 'No significant impact.',
      );
      if (items.length) return items.slice(0, 2);
    }
    return exp.summary ? [exp.summary] : [];
  }

  get mistakeHint(): string {
    const exp = this.mistakePrompt?.analysis.explanation;
    return exp?.bestMoveHint || exp?.coachTip || 'Look for a safer or more constructive point-making play.';
  }

  checkerItems(value: number): { white: boolean; badge: string | null }[] {
    const abs = Math.abs(value);
    if (abs === 0) return [];
    const white = value > 0;
    const visible = Math.min(abs, 5);
    return Array.from({ length: visible }, (_, idx) => ({
      white,
      badge: idx === visible - 1 && abs > 5 ? String(abs) : null,
    }));
  }

  range(count: number): number[] {
    return Array.from({ length: count }, (_, i) => i);
  }

  pointClasses(pointIndex: number, isTop: boolean): string {
    const isDark = pointIndex % 2 === 0;
    const isDouble = this.doubleMakeTargets.has(pointIndex);
    return [
      'point',
      isTop ? 'point-top' : 'point-bottom',
      isDark ? 'point-dark' : 'point-light',
      !this.effectiveDisabled && this.selectedFrom === pointIndex ? 'point-selected' : '',
      this.targetDestinations.has(pointIndex) ? 'point-target' : '',
      this.combinedTargets.has(pointIndex) ? 'point-combined-target' : '',
      isDouble ? 'point-double-target' : '',
      this.movableSources.has(pointIndex) && this.selectedFrom === null && !isDouble ? 'point-movable' : '',
    ]
      .filter(Boolean)
      .join(' ');
  }

  pointTitle(pointIndex: number): string {
    const combined = this.combinedTargets.get(pointIndex);
    if (combined) return `Move using dice ${combined.moves.map((m) => m.dieUsed).join(' + ')}`;
    if (this.doubleMakeTargets.has(pointIndex)) return 'Click to move 2 checkers here';
    return '';
  }

  onPointClick(point: number): void {
    if (this.effectiveDisabled) return;
    this.selectPoint.emit(point);
  }
}
