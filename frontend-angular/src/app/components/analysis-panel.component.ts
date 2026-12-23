import { Component, EventEmitter, Input, Output, signal } from '@angular/core';
import {
  BlunderLevel,
  BoardPreviewMode,
  CoachingMode,
  DoubleSuggestionResponse,
  MoveAnalysisResponse,
  MoveSuggestionResponse,
} from '../models/game.models';

export interface AnalysisSessionStats {
  turnsAnalyzed: number;
  blunderCount: number;
  totalEquityLoss: number;
}

const POSITION_TYPE_LABELS: Record<string, string> = {
  race: 'Race',
  contact: 'Contact',
  blitz: 'Blitz',
  holding: 'Holding Game',
  primeVsPrime: 'Prime vs Prime',
  backgame: 'Backgame',
};

const FEATURE_TOOLTIPS: Record<string, string> = {
  playerPipCount: 'Total pips needed for your checkers to bear off. Lower is ahead in the race.',
  opponentPipCount: 'Total pips needed for your opponent to bear off.',
  pipDifference: 'Your pips minus opponent pips (negative means you lead the race).',
  playerMadePoints: 'Points where you hold 2 or more checkers (safe & blocking).',
  playerHomeBoardStrength: 'Number of made points in your home board (out of 6).',
  playerLongestPrime: 'Longest consecutive wall of made points blocking the opponent.',
  playerAnchors: 'Made points inside your opponent’s home board.',
  playerBlotCount: 'Single exposed checkers that can be hit.',
  playerDirectShots: 'Blots your opponent can hit with a single die (1–6 pips).',
  playerIndirectShots: 'Blots your opponent can hit with two dice (7–12 pips).',
  opponentBarCheckers: 'Opponent checkers stuck on the bar after being hit.',
  playerEscapedCheckers: 'Checkers safely past your opponent’s farthest checker.',
  playerTrappedCheckers: 'Checkers stuck behind a 3+ point opponent prime.',
  playerWastage: 'Extra checkers stacked beyond 3 on a single point.',
  playerBorneOff: 'Checkers already removed from the board.',
};

@Component({
  selector: 'app-analysis-panel',
  standalone: true,
  template: `
    <section class="analysis-panel" aria-label="GNU Backgammon move analysis">
      <div class="analysis-header">
        <div class="analysis-title-group">
          <div class="analysis-title-row">
            <h2 class="analysis-title">GNU Backgammon</h2>
            <div class="segmented-control analysis-mode-toggle" role="group" aria-label="Coaching mode">
              <button
                type="button"
                class="segmented-btn"
                [class.segmented-btn-active]="coachingMode === 'ANALYSIS'"
                (click)="coachingModeChange.emit('ANALYSIS')"
              >
                Analysis
              </button>
              <button
                type="button"
                class="segmented-btn"
                [class.segmented-btn-active]="coachingMode === 'TRAINING'"
                (click)="coachingModeChange.emit('TRAINING')"
              >
                Training
              </button>
            </div>
          </div>

          @if (analysis && coachingMode !== 'TRAINING') {
            <div class="analysis-meta">
              <span class="meta-pill">Turn {{ analysis.turnNumber }} · {{ analysis.player }}</span>
              <span class="meta-pill">Roll {{ analysis.dice.join('-') }}</span>
              <span class="meta-pill meta-pill-type">{{ posLabel(analysis.positionType) }}</span>
              <span class="meta-pill">{{ analysis.plies }}-ply · {{ analysis.durationMs }}ms</span>
            </div>
          }
        </div>

        <div class="analysis-stats-bar">
          <div class="stat-chip"><span class="stat-label">Analyzed</span><span class="stat-value">{{ stats.turnsAnalyzed }}</span></div>
          <div class="stat-chip"><span class="stat-label">Blunders</span><span class="stat-value" [class.stat-danger]="stats.blunderCount > 0">{{ stats.blunderCount }}</span></div>
          <div class="stat-chip"><span class="stat-label">Avg Loss</span><span class="stat-value">{{ avgLoss.toFixed(3) }}</span></div>
          @if (analysis && coachingMode !== 'TRAINING') {
            <span [class]="badgeClass(analysis.blunderLevel, analysis.isBestMove, analysis.forcedMove)">
              {{ badgeText(analysis) }}
            </span>
          }
          <button type="button" class="btn export-mat-btn" (click)="exportMat.emit()">Export .mat</button>
          <button type="button" class="btn export-mat-btn" (click)="openStudyReport.emit()">Study Report</button>
        </div>
      </div>

      @if (coachingMode === 'TRAINING') {
        @if (showingDoubleHints) {
          <div class="training-suggestion-card" aria-label="Double decision training hints">
            <div class="training-header">
              <span class="training-badge badge-training">Double Decision · Hints</span>
              @if (doubleSuggestion) {
                <div class="training-header-right">
                  <span class="meta-pill">Cube {{ doubleSuggestion.currentCubeValue }} → {{ doubleSuggestion.proposedCubeValue }}</span>
                  <label class="solution-toggle-row training-toggle-row">
                    <span class="solution-toggle-label">Show Suggested Decision</span>
                    <button
                      type="button"
                      role="switch"
                      [attr.aria-checked]="showSuggestedDouble"
                      class="toggle-switch"
                      [class.toggle-on]="showSuggestedDouble"
                      (click)="toggleShowSuggestedDouble.emit()"
                    >
                      <span class="toggle-thumb"></span>
                    </button>
                  </label>
                </div>
              }
            </div>

            @if (doubleSuggestionLoading) {
              <div class="analysis-loading training-loading">
                <span class="analysis-spinner" aria-hidden="true"></span>
                <span>Analyzing double offer for training hints...</span>
              </div>
            } @else if (doubleSuggestionError) {
              <div class="analysis-error" role="alert">
                <span>Double hints unavailable: {{ doubleSuggestionError }}</span>
                <button type="button" class="btn error-action-btn" (click)="retryDoubleSuggest.emit()">Retry</button>
              </div>
            } @else if (doubleSuggestion) {
              <div class="training-body">
                <div class="training-section-label">What to look for</div>
                <ul class="training-reasons training-hints-list">
                  @for (hint of doubleHints; track $index) { <li>{{ hint }}</li> }
                </ul>
                @if (showSuggestedDouble) {
                  <div class="training-revealed-block">
                    <div class="training-move-row">
                      <div
                        class="training-double-verdict"
                        [class.verdict-take]="doubleSuggestion.recommendedTake"
                        [class.verdict-pass]="!doubleSuggestion.recommendedTake"
                      >
                        {{ doubleSuggestion.recommendedTake ? 'Take' : 'Pass (Drop)' }}
                      </div>
                      @if (doubleSuggestion.borderline) { <span class="meta-pill">Close decision</span> }
                    </div>
                    <div class="move-card-metrics">
                      <span>Take Eq: <strong>{{ formatEq(doubleSuggestion.takeEquity) }}</strong></span>
                      <span>Pass Eq: <strong>{{ formatEq(doubleSuggestion.passEquity) }}</strong></span>
                      <span>Win: <strong>{{ formatPct(doubleSuggestion.winProb) }}</strong></span>
                      <span>Lose G: <strong>{{ formatPct(doubleSuggestion.loseGammonProb) }}</strong></span>
                    </div>
                  </div>
                }
              </div>
            }
          </div>
        } @else {
          <div class="training-suggestion-card" aria-label="Training hints">
            <div class="training-header">
              <span class="training-badge" [class.badge-neutral]="suggestion?.forcedMove" [class.badge-training]="!suggestion?.forcedMove">
                {{ suggestion ? (suggestion.forcedMove ? 'Current Move · Forced' : 'Current Move · Hints') : 'Current Move' }}
              </span>
              @if (suggestion) {
                <div class="training-header-right">
                  <span class="meta-pill">Dice {{ suggestion.remainingDice.join('-') }}</span>
                  <label class="solution-toggle-row training-toggle-row">
                    <span class="solution-toggle-label">Show Suggested Move</span>
                    <button
                      type="button"
                      role="switch"
                      [attr.aria-checked]="showSuggestedMove"
                      class="toggle-switch"
                      [class.toggle-on]="showSuggestedMove"
                      (click)="toggleShowSuggestedMove.emit()"
                    >
                      <span class="toggle-thumb"></span>
                    </button>
                  </label>
                </div>
              }
            </div>

            @if (suggestionLoading) {
              <div class="analysis-loading training-loading">
                <span class="analysis-spinner" aria-hidden="true"></span>
                <span>Analyzing position for training hints...</span>
              </div>
            } @else if (suggestionError) {
              <div class="analysis-error" role="alert">
                <span>Hints unavailable: {{ suggestionError }}</span>
                <button type="button" class="btn error-action-btn" (click)="retrySuggest.emit()">Retry</button>
              </div>
            } @else if (suggestion) {
              <div class="training-body">
                <div class="training-section-label">What to think about</div>
                <ul class="training-reasons training-hints-list">
                  @for (hint of moveHints; track $index) { <li>{{ hint }}</li> }
                </ul>
                @if (showSuggestedMove) {
                  <div class="training-revealed-block">
                    <div class="training-move-row">
                      <div class="training-move-notation">{{ suggestion.bestMove.notation }}</div>
                      <button
                        type="button"
                        class="preview-btn"
                        [class.preview-btn-active]="previewMode === 'suggested'"
                        (click)="previewModeChange.emit(previewMode === 'suggested' ? 'live' : 'suggested')"
                      >
                        {{ previewMode === 'suggested' ? 'Back to Live' : 'Preview Move' }}
                      </button>
                    </div>
                    <div class="move-card-metrics">
                      <span>Eq: <strong>{{ formatEq(suggestion.bestMove.equity) }}</strong></span>
                      <span>Win: <strong>{{ formatPct(suggestion.bestMove.winProb) }}</strong></span>
                      <span>G: <strong>{{ formatPct(suggestion.bestMove.gammonProb) }}</strong></span>
                    </div>
                    @if (suggestion.topMoves.length > 1) {
                      <div class="training-alts">
                        <span class="training-alts-label">Alternatives:</span>
                        @for (cand of suggestion.topMoves.slice(1); track cand.rank) {
                          <span class="training-alt-item">
                            #{{ cand.rank }} <strong>{{ cand.notation }}</strong>
                            ({{ cand.equityDiff > -0.0005 ? '0.000' : cand.equityDiff.toFixed(3) }})
                          </span>
                        }
                      </div>
                    }
                  </div>
                }
              </div>
            } @else {
              <div class="training-idle">
                {{
                  isCpuTurn
                    ? 'Waiting for CPU turn...'
                    : waitingForConfirm
                      ? 'Confirm or undo your move to see post-turn analysis.'
                      : 'Roll the dice to see what to think about before you move.'
                }}
              </div>
            }
          </div>
        }
      }

      @if (loading) {
        <div class="analysis-loading">
          <span class="analysis-spinner" aria-hidden="true"></span>
          <span>{{ coachingMode === 'TRAINING' ? 'Analyzing your previous move...' : 'Running GNU Backgammon neural network analysis...' }}</span>
        </div>
      }

      @if (error) {
        <div class="analysis-error" role="alert">
          <span>Analysis unavailable: {{ error }}</span>
          <button type="button" class="btn error-action-btn" (click)="retryAnalyze.emit()">Retry</button>
        </div>
      }

      @if (!analysis && !loading && !error && coachingMode !== 'TRAINING') {
        <div class="analysis-empty">
          Confirm your first turn to see real-time GNU Backgammon equity evaluation, blunder detection, and coaching explanations.
        </div>
      }

      @if (analysis) {
        <div [class]="coachingMode === 'TRAINING' ? 'analysis-body previous-move-section' : 'analysis-body'">
          <div class="move-compare-grid">
            <div
              class="move-card"
              [class.move-card-blunder]="analysis.isBlunder"
              [class.move-card-mistake]="!analysis.isBlunder && analysis.isMistake"
              [class.move-card-best]="!analysis.isBlunder && !analysis.isMistake && analysis.isBestMove"
            >
              <div class="move-card-label">{{ coachingMode === 'TRAINING' ? 'Previous Move' : 'Your Move' }}</div>
              <div class="move-card-notation">{{ analysis.playedMove.notation }}</div>
              <div class="move-card-metrics">
                <span>Eq: <strong>{{ formatEq(analysis.playedMove.equity) }}</strong></span>
                <span>Win: <strong>{{ formatPct(analysis.playedMove.winProb) }}</strong></span>
                <span>G: <strong>{{ formatPct(analysis.playedMove.gammonProb) }}</strong></span>
              </div>
            </div>

            <div class="move-card move-card-loss">
              <div class="move-card-label">Equity Loss</div>
              <div
                class="move-card-loss-val"
                [class.loss-bad]="analysis.isBlunder"
                [class.loss-good]="!analysis.isBlunder && analysis.equityLoss < 0.02"
                [class.loss-mid]="!analysis.isBlunder && analysis.equityLoss >= 0.02"
              >
                {{ analysis.equityLoss < 0.0005 ? '0.000' : '-' + analysis.equityLoss.toFixed(3) }}
              </div>
              <div class="move-card-metrics"><span>Threshold: {{ analysis.blunderThreshold.toFixed(2) }}</span></div>
            </div>

            @if (solutionVisible) {
              <div class="move-card move-card-best">
                <div class="move-card-label">GNUbg Best Move</div>
                <div class="move-card-notation">{{ analysis.bestMove.notation }}</div>
                <div class="move-card-metrics">
                  <span>Eq: <strong>{{ formatEq(analysis.bestMove.equity) }}</strong></span>
                  <span>Win: <strong>{{ formatPct(analysis.bestMove.winProb) }}</strong></span>
                  <span>G: <strong>{{ formatPct(analysis.bestMove.gammonProb) }}</strong></span>
                </div>
              </div>
            } @else {
              <div class="move-card move-card-hidden">
                <div class="move-card-label">GNUbg Best Move</div>
                <div class="move-card-notation move-hidden-label">Hidden</div>
                <div class="move-card-metrics"><span>Toggle "Show Correct Move" to reveal</span></div>
              </div>
            }
          </div>

          <div class="analysis-toolbar">
            <div class="preview-bar" role="group" aria-label="Board position preview">
              <span class="preview-bar-label">Board Preview:</span>
              <button type="button" class="preview-btn" [class.preview-btn-active]="previewMode === 'live'" (click)="previewModeChange.emit('live')">Live Board</button>
              <button type="button" class="preview-btn" [class.preview-btn-active]="previewMode === 'original'" (click)="previewModeChange.emit('original')">Before Move</button>
              <button type="button" class="preview-btn" [class.preview-btn-active]="previewMode === 'played'" (click)="previewModeChange.emit('played')">After Played</button>
              @if (solutionVisible) {
                <button type="button" class="preview-btn" [class.preview-btn-active]="previewMode === 'best'" (click)="previewModeChange.emit('best')">After Best</button>
              }
            </div>

            @if (canToggleSolution) {
              <label class="solution-toggle-row">
                <span class="solution-toggle-label">Show Correct Move</span>
                <button
                  type="button"
                  role="switch"
                  [attr.aria-checked]="showCorrectMove"
                  class="toggle-switch"
                  [class.toggle-on]="showCorrectMove"
                  (click)="toggleShowCorrectMove.emit()"
                >
                  <span class="toggle-thumb"></span>
                </button>
              </label>
            }
          </div>

          <div class="analysis-tabs" role="tablist">
            <button type="button" role="tab" class="analysis-tab" [class.analysis-tab-active]="activeTab() === 'simple'" (click)="activeTab.set('simple')">Simple Coach</button>
            <button type="button" role="tab" class="analysis-tab" [class.analysis-tab-active]="activeTab() === 'detailed'" (click)="activeTab.set('detailed')">Detailed &amp; Features</button>
            <button type="button" role="tab" class="analysis-tab" [class.analysis-tab-active]="activeTab() === 'raw'" (click)="activeTab.set('raw')">Top Moves (GNUbg)</button>
          </div>

          @if (activeTab() === 'simple' && analysis.explanation) {
            <div class="tab-content-simple">
              <div class="coach-summary">
                <p>{{ analysis.explanation.summary }}</p>
                <div class="coach-meta">
                  <span class="meta-pill">Coach: {{ analysis.explanation.provider }}</span>
                  <span class="meta-pill">Confidence: {{ analysis.explanation.confidence }}</span>
                </div>
              </div>
              <div class="simple-trio">
                <div class="simple-card"><div class="simple-card-title">Race</div><p>{{ analysis.explanation.simple.race }}</p></div>
                <div class="simple-card"><div class="simple-card-title">Board</div><p>{{ analysis.explanation.simple.board }}</p></div>
                <div class="simple-card"><div class="simple-card-title">Threat</div><p>{{ analysis.explanation.simple.threat }}</p></div>
              </div>
              @if (!analysis.isBestMove && !analysis.forcedMove && analysis.explanation.bestMoveHint) {
                <div class="coach-hint"><strong>Hint:</strong> {{ analysis.explanation.bestMoveHint }}</div>
              }
              @if (analysis.explanation.coachTip) {
                <div class="coach-tip"><strong>Coach Tip:</strong> {{ analysis.explanation.coachTip }}</div>
              }
            </div>
          }

          @if (activeTab() === 'detailed') {
            <div class="tab-content-detailed">
              @if (analysis.explanation?.reasons?.length) {
                <div class="reasons-block">
                  <h3>Key Strategic Reasons</h3>
                  <ul>
                    @for (reason of analysis.explanation!.reasons; track $index) { <li>{{ reason }}</li> }
                  </ul>
                </div>
              }
              <div class="features-table-wrap">
                <h3>Feature Comparison (Played vs Best)</h3>
                <table class="features-table">
                  <thead><tr><th>Feature</th><th>Played</th><th>Best</th><th>Delta</th></tr></thead>
                  <tbody>
                    @for (d of displayedDeltas; track d.feature) {
                      <tr [class.feature-row-notable]="d.notable">
                        <td [title]="featureTooltip(d.feature, d.label)">{{ d.label }}</td>
                        <td>{{ d.playedValue }}</td>
                        <td>{{ d.bestValue }}</td>
                        <td [class.delta-zero]="d.delta === 0" [class.delta-nonzero]="d.delta !== 0">{{ d.delta > 0 ? '+' + d.delta : d.delta }}</td>
                      </tr>
                    }
                  </tbody>
                </table>
              </div>
            </div>
          }

          @if (activeTab() === 'raw') {
            <div class="tab-content-raw">
              @if (solutionVisible) {
                <table class="candidates-table">
                  <thead><tr><th>#</th><th>Move</th><th>Equity</th><th>Diff</th><th>Win %</th><th>Win G %</th><th>Lose G %</th></tr></thead>
                  <tbody>
                    @for (cand of analysis.topMoves; track cand.rank + '-' + cand.notation) {
                      <tr [class.cand-row-played]="cand.isPlayed" [class.cand-row-best]="cand.rank === 1">
                        <td>{{ cand.rank }}</td>
                        <td class="cand-notation">
                          {{ cand.notation }}
                          @if (cand.isPlayed) { <span class="cand-tag tag-played">Played</span> }
                          @if (cand.rank === 1) { <span class="cand-tag tag-best">Best</span> }
                        </td>
                        <td>{{ formatEq(cand.equity) }}</td>
                        <td>{{ cand.equityDiff > -0.0005 ? '0.000' : cand.equityDiff.toFixed(3) }}</td>
                        <td>{{ formatPct(cand.winProb) }}</td>
                        <td>{{ formatPct(cand.gammonProb) }}</td>
                        <td>{{ formatPct(cand.loseGammonProb) }}</td>
                      </tr>
                    }
                  </tbody>
                </table>
              } @else {
                <div class="solution-locked-box">
                  <p>The correct move and top candidate rankings are hidden so you can find a better play yourself.</p>
                  <button type="button" class="btn" (click)="toggleShowCorrectMove.emit()">Show Correct Move</button>
                </div>
              }
            </div>
          }
        </div>
      }
    </section>
  `,
})
export class AnalysisPanelComponent {
  @Input() coachingMode: CoachingMode = 'ANALYSIS';
  @Input() analysis: MoveAnalysisResponse | null = null;
  @Input() loading = false;
  @Input() error: string | null = null;
  @Input() suggestion: MoveSuggestionResponse | null = null;
  @Input() suggestionLoading = false;
  @Input() suggestionError: string | null = null;
  @Input() showSuggestedMove = false;
  @Input() doubleSuggestion: DoubleSuggestionResponse | null = null;
  @Input() doubleSuggestionLoading = false;
  @Input() doubleSuggestionError: string | null = null;
  @Input() showSuggestedDouble = false;
  @Input() waitingForDoubleResponse = false;
  @Input() waitingForConfirm = false;
  @Input() isCpuTurn = false;
  @Input() previewMode: BoardPreviewMode = 'live';
  @Input() stats: AnalysisSessionStats = { turnsAnalyzed: 0, blunderCount: 0, totalEquityLoss: 0 };
  @Input() showCorrectMove = false;

  @Output() coachingModeChange = new EventEmitter<CoachingMode>();
  @Output() toggleShowSuggestedMove = new EventEmitter<void>();
  @Output() retrySuggest = new EventEmitter<void>();
  @Output() toggleShowSuggestedDouble = new EventEmitter<void>();
  @Output() retryDoubleSuggest = new EventEmitter<void>();
  @Output() previewModeChange = new EventEmitter<BoardPreviewMode>();
  @Output() toggleShowCorrectMove = new EventEmitter<void>();
  @Output() retryAnalyze = new EventEmitter<void>();
  @Output() exportMat = new EventEmitter<void>();
  @Output() openStudyReport = new EventEmitter<void>();

  readonly activeTab = signal<'simple' | 'detailed' | 'raw'>('simple');

  get avgLoss(): number {
    return this.stats.turnsAnalyzed > 0 ? this.stats.totalEquityLoss / this.stats.turnsAnalyzed : 0;
  }

  get solutionVisible(): boolean {
    return Boolean(this.analysis && (this.showCorrectMove || this.analysis.isBestMove || this.analysis.forcedMove));
  }

  get canToggleSolution(): boolean {
    return Boolean(this.analysis && !this.analysis.isBestMove && !this.analysis.forcedMove);
  }

  get showingDoubleHints(): boolean {
    return Boolean(
      this.waitingForDoubleResponse ||
        this.doubleSuggestion ||
        this.doubleSuggestionLoading ||
        this.doubleSuggestionError,
    );
  }

  get doubleHints(): string[] {
    return this.doubleSuggestion?.hints?.length
      ? this.doubleSuggestion.hints
      : ['Compare the pip count, gammon risk, and your counterplay before deciding.'];
  }

  get moveHints(): string[] {
    return this.suggestion?.hints?.length
      ? this.suggestion.hints
      : ['Balance point-making, safety, and racing pips.'];
  }

  get displayedDeltas() {
    if (!this.analysis) return [];
    return this.analysis.features.deltas
      .filter((d) => d.notable || d.feature.startsWith('player'))
      .slice(0, 14);
  }

  posLabel(type: string): string {
    return POSITION_TYPE_LABELS[type] ?? type;
  }

  featureTooltip(feature: string, fallback: string): string {
    return FEATURE_TOOLTIPS[feature] ?? fallback;
  }

  badgeClass(level: BlunderLevel, isBest: boolean, forced: boolean): string {
    if (forced) return 'analysis-badge badge-neutral';
    if (isBest || level === 'NONE') return 'analysis-badge badge-best';
    switch (level) {
      case 'MINOR_MISTAKE': return 'analysis-badge badge-minor-mistake';
      case 'MISTAKE': return 'analysis-badge badge-mistake';
      case 'BLUNDER': return 'analysis-badge badge-blunder';
      case 'HUGE_BLUNDER': return 'analysis-badge badge-huge';
    }
  }

  badgeText(analysis: MoveAnalysisResponse): string {
    if (analysis.forcedMove) return 'Forced Move';
    if (analysis.isBestMove) return 'Best Move';
    if (analysis.blunderLevel === 'NONE') return 'Good Move';
    return analysis.blunderLabel || analysis.blunderLevel;
  }

  formatEq(value: number): string {
    return `${value >= 0 ? '+' : ''}${value.toFixed(3)}`;
  }

  formatPct(prob: number): string {
    return `${(prob * 100).toFixed(1)}%`;
  }
}
