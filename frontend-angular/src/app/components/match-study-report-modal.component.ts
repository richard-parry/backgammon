import { Component, EventEmitter, HostListener, Input, OnChanges, Output, SimpleChanges, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  GameState,
  GeminiModelId,
  KeyMoment,
  MatchStudyReportResponse,
  Player,
  STUDY_COUNT_OPTIONS,
  STUDY_DATE_OPTIONS,
  StudyChatMessage,
  StudyScopePreset,
} from '../models/game.models';

function formatShortDate(iso: string): string {
  return iso && iso.length >= 10 ? iso.substring(0, 10) : iso || '';
}

function formatModelLabel(model: string): string {
  if (model === 'gemini-4-neon') return 'Gemini 4 Neon';
  if (model === 'gemini-4-hydrogen') return 'Gemini 4 Hydrogen';
  if (model === 'gemini-4-carbon') return 'Gemini 4 Carbon';
  return 'Local GNUbg Fallback';
}

function buildMarkdownReport(report: MatchStudyReportResponse): string {
  const lines: string[] = [];
  const isMulti = report.matchesAnalyzed > 1;
  lines.push(
    isMulti
      ? `# Multi-Match Study Report — ${report.analyzedPlayer} (${report.scopeLabel})`
      : `# Post-Match Study Report — ${report.analyzedPlayer} vs ${report.opponentName}`,
  );
  lines.push('');
  lines.push(`- **Range:** ${report.scopeLabel} (${formatShortDate(report.rangeStart)} → ${formatShortDate(report.rangeEnd)})`);
  lines.push(`- **Matches:** ${report.matchesAnalyzed} (W: ${report.matchesWon}, L: ${report.matchesLost})`);
  lines.push(`- **Estimated PR:** ${report.stats.estimatedPr.toFixed(1)} (${report.stats.skillTier})`);
  lines.push('');
  lines.push(`## ${report.headline}`);
  lines.push('', report.executiveSummary, '');
  if (report.strengths.length) {
    lines.push('## Strengths', ...report.strengths.map((s) => `- ${s}`), '');
  }
  if (report.recurringLeaks.length) {
    lines.push('## Recurring Leaks');
    for (const l of report.recurringLeaks) {
      lines.push(`### [${l.severity}] ${l.title} (${l.category})`, `- **Evidence:** ${l.evidence}`, `- **Fix:** ${l.fix}`, '');
    }
  }
  if (report.nextMatchFocus) lines.push('## Next Match Focus', report.nextMatchFocus);
  return lines.join('\n');
}

@Component({
  selector: 'app-match-study-report-modal',
  standalone: true,
  imports: [FormsModule],
  template: `
    @if (open && game) {
      <div class="modal-backdrop study-modal-backdrop" role="dialog" aria-modal="true" (click)="onBackdropClick($event)">
        <div class="modal-card study-modal-card">
          <div class="study-header">
            <div class="study-header-left">
              <div class="study-title-row">
                <h2>Study Report &amp; Match Trends</h2>
                @if (report) {
                  <span class="study-provider-badge" [class.provider-gemini]="report.provider === 'gemini'" [class.provider-local]="report.provider !== 'gemini'">
                    {{ report.provider === 'gemini' ? formatModel(report.model) : 'Local GNUbg Fallback' }}
                  </span>
                }
              </div>
              <p class="modal-subtitle">Cumulative GNU Backgammon analysis &amp; Gemini 4 coaching — spot what's improving and what's slipping.</p>
            </div>

            <div class="study-header-controls">
              <div class="segmented-control">
                <button type="button" class="segmented-btn" [class.segmented-btn-active]="selectedModel === 'gemini-4-hydrogen'" (click)="modelChange.emit('gemini-4-hydrogen')" [disabled]="loading">Fast · Hydrogen</button>
                <button type="button" class="segmented-btn" [class.segmented-btn-active]="selectedModel === 'gemini-4-neon'" (click)="modelChange.emit('gemini-4-neon')" [disabled]="loading">Deep · Neon</button>
              </div>
              @if (game.gameMode === 'TWO_PLAYER') {
                <div class="segmented-control">
                  <button type="button" class="segmented-btn" [class.segmented-btn-active]="selectedPlayer === 'WHITE'" (click)="playerChange.emit('WHITE')" [disabled]="loading">White</button>
                  <button type="button" class="segmented-btn" [class.segmented-btn-active]="selectedPlayer === 'BLACK'" (click)="playerChange.emit('BLACK')" [disabled]="loading">Black</button>
                </div>
              }
              <button type="button" class="btn" (click)="emitGenerate()" [disabled]="loading">{{ report ? 'Regenerate' : 'Generate' }}</button>
              <button type="button" class="btn" (click)="downloadMarkdown()" [disabled]="!report || loading">Download .md</button>
              <button type="button" class="btn" (click)="close.emit()" [disabled]="loading">Close</button>
            </div>
          </div>

          <div class="study-scope-bar">
            <div class="study-scope-group">
              <span class="study-scope-label">Matches:</span>
              <div class="study-scope-pills">
                @for (opt of countOptions; track opt.value) {
                  <button type="button" class="preview-btn" [class.preview-btn-active]="selectedScope === opt.value" (click)="selectScope(opt.value)" [disabled]="loading">{{ opt.label }}</button>
                }
              </div>
            </div>
            <div class="study-scope-group">
              <span class="study-scope-label">Period:</span>
              <div class="study-scope-pills">
                @for (opt of dateOptions; track opt.value) {
                  <button type="button" class="preview-btn" [class.preview-btn-active]="selectedScope === opt.value" (click)="selectScope(opt.value)" [disabled]="loading">{{ opt.label }}</button>
                }
                @if (selectedScope === 'FROM_DATE') {
                  <div class="study-date-picker-wrap">
                    <input type="date" class="study-date-input" [ngModel]="selectedFromDate" (ngModelChange)="fromDateChange.emit($event)" [disabled]="loading" />
                    <button type="button" class="preview-btn preview-btn-active" (click)="emitGenerate()" [disabled]="loading || !selectedFromDate">Apply</button>
                  </div>
                }
              </div>
            </div>
          </div>

          @if (loading) {
            <div class="study-loading-box">
              <span class="analysis-spinner" aria-hidden="true"></span>
              <div><strong>Building your Study Report…</strong><p>Evaluating matches with GNU Backgammon and analyzing trends via {{ formatModel(selectedModel) }}.</p></div>
            </div>
          } @else if (error) {
            <div class="analysis-error" role="alert">
              <span>{{ error }}</span>
              <button type="button" class="btn error-action-btn" (click)="emitGenerate()">Retry</button>
            </div>
          } @else if (report) {
            <div class="study-content">
              @if (report.fallbackNotice) {
                <div class="study-fallback-banner"><strong>Offline / Fallback Mode:</strong> {{ report.fallbackNotice }}</div>
              }

              <div class="study-stats-strip">
                <div class="study-stat-tile study-stat-pr">
                  <span class="stat-label">Estimated PR</span>
                  <span class="study-pr-val">{{ report.stats.estimatedPr.toFixed(1) }}</span>
                  <span class="study-tier-label">{{ report.stats.skillTier }}</span>
                </div>
                <div class="study-stat-tile"><span class="stat-label">Matches</span><span class="study-stat-num">{{ report.matchesAnalyzed }}</span></div>
                <div class="study-stat-tile"><span class="stat-label">Turns Analyzed</span><span class="study-stat-num">{{ report.stats.totalTurnsAnalyzed }}</span></div>
                <div class="study-stat-tile"><span class="stat-label">Best Moves</span><span class="study-stat-num study-num-good">{{ report.stats.bestMoveCount }} <small>({{ bestPct }}%)</small></span></div>
                <div class="study-stat-tile"><span class="stat-label">Blunders</span><span class="study-stat-num" [class.stat-danger]="totalBlunders > 0">{{ totalBlunders }}</span></div>
                <div class="study-stat-tile"><span class="stat-label">Avg Eq Loss</span><span class="study-stat-num">{{ report.stats.averageEquityLoss.toFixed(4) }}</span></div>
              </div>

              <div class="study-summary-box">
                <h3 class="study-headline">{{ report.headline }}</h3>
                <p class="study-exec-summary">{{ report.executiveSummary }}</p>
                @if (report.nextMatchFocus) {
                  <div class="study-next-focus"><strong>Next Match Focus:</strong> {{ report.nextMatchFocus }}</div>
                }
              </div>

              <div class="analysis-tabs study-tabs" role="tablist">
                <button type="button" class="analysis-tab" [class.analysis-tab-active]="activeTab() === 'trends'" (click)="activeTab.set('trends')">Trends{{ isMulti ? ' (' + report.matchesAnalyzed + ')' : '' }}</button>
                <button type="button" class="analysis-tab" [class.analysis-tab-active]="activeTab() === 'overview'" (click)="activeTab.set('overview')">Overview &amp; Leaks</button>
                <button type="button" class="analysis-tab" [class.analysis-tab-active]="activeTab() === 'moments'" (click)="activeTab.set('moments')">Key Moments ({{ report.keyMoments.length }})</button>
                <button type="button" class="analysis-tab" [class.analysis-tab-active]="activeTab() === 'plan'" (click)="activeTab.set('plan')">Study Plan ({{ report.studyPlan.length }})</button>
                <button type="button" class="analysis-tab" [class.analysis-tab-active]="activeTab() === 'coach'" (click)="activeTab.set('coach')">Ask Coach</button>
              </div>

              <div class="study-tab-panel">
                @if (activeTab() === 'trends') {
                  <div class="study-trends-tab">
                    <div class="study-trend-banner">
                      <div class="study-trend-banner-top">
                        <span [class]="trendPillClass(report.trends.overallDirection)">{{ trendPillLabel(report.trends.overallDirection) }}</span>
                      </div>
                      <p class="study-trend-summary-text">{{ report.trends.trendSummary }}</p>
                    </div>
                    @if (isMulti) {
                      <div class="study-trend-columns">
                        <div class="study-trend-col">
                          <h4 class="trend-heading-up">Getting Better</h4>
                          @for (item of report.trends.improvingHighlights; track $index) {
                            <div class="study-trend-card study-trend-card-up">
                              <div class="study-trend-card-title">{{ item.area }}</div>
                              <p class="study-leak-text">{{ item.summary }}</p>
                              <div class="study-trend-evidence">{{ item.evidence }}</div>
                            </div>
                          }
                        </div>
                        <div class="study-trend-col">
                          <h4 class="trend-heading-down">Getting Worse</h4>
                          @for (item of report.trends.worseningAlerts; track $index) {
                            <div class="study-trend-card study-trend-card-down">
                              <div class="study-trend-card-title">{{ item.area }}</div>
                              <p class="study-leak-text">{{ item.summary }}</p>
                              <div class="study-trend-evidence">{{ item.evidence }}</div>
                              <p class="study-leak-fix"><strong>Fix:</strong> {{ item.action }}</p>
                            </div>
                          }
                        </div>
                      </div>
                      @if (prChartPath) {
                        <div class="study-chart-card">
                          <div class="study-chart-header"><h4>PR Over Time</h4><span class="study-muted-text">Lower PR is better</span></div>
                          <svg viewBox="0 0 640 165" class="study-pr-chart">
                            <line x1="40" y1="18" x2="40" y2="139" stroke="#574c42" stroke-width="1" />
                            <line x1="40" y1="139" x2="622" y2="139" stroke="#574c42" stroke-width="1" />
                            <line x1="40" [attr.y1]="prAvgY" x2="622" [attr.y2]="prAvgY" stroke="#f0b429" stroke-width="1.2" stroke-dasharray="5 4" opacity="0.7" />
                            <text x="34" y="22" text-anchor="end" font-size="10" fill="#b8aea2">{{ prMaxLabel }}</text>
                            <text x="34" y="142" text-anchor="end" font-size="10" fill="#b8aea2">0</text>
                            <path [attr.d]="prChartPath" fill="none" stroke="#38bdf8" stroke-width="2.4" stroke-linejoin="round" stroke-linecap="round" />
                          </svg>
                        </div>
                      }
                    }
                  </div>
                }

                @if (activeTab() === 'overview') {
                  <div class="study-overview-grid">
                    <div class="study-section-card">
                      <h4>Strengths</h4>
                      <ul class="study-list">
                        @for (s of report.strengths; track $index) { <li>{{ s }}</li> }
                      </ul>
                      <h4 style="margin-top: 1rem;">Doubling Cube Feedback</h4>
                      <p class="study-cube-text">{{ report.cubeFeedback }}</p>
                    </div>
                    <div class="study-section-card">
                      <h4>Position-Type Breakdown</h4>
                      <table class="features-table">
                        <thead><tr><th>Type</th><th>Turns</th><th>Total Loss</th><th>Avg Loss</th><th>Blunders</th></tr></thead>
                        <tbody>
                          @for (p of report.positionTypeBreakdown; track p.positionType) {
                            <tr>
                              <td>{{ p.label }}</td>
                              <td>{{ p.turnCount }}</td>
                              <td>{{ p.totalEquityLoss.toFixed(4) }}</td>
                              <td>{{ p.avgEquityLoss.toFixed(4) }}</td>
                              <td [class.stat-danger]="p.blunderCount > 0">{{ p.blunderCount }}</td>
                            </tr>
                          }
                        </tbody>
                      </table>
                    </div>
                    <div class="study-leaks-section">
                      <h4>Recurring Leaks</h4>
                      <div class="study-leaks-grid">
                        @for (leak of report.recurringLeaks; track $index) {
                          <div class="study-leak-card">
                            <div class="study-leak-header">
                              <span [class]="severityBadgeClass(leak.severity)">{{ leak.severity }}</span>
                              <span class="meta-pill">{{ leak.category }}</span>
                            </div>
                            <div class="study-leak-title">{{ leak.title }}</div>
                            <p class="study-leak-text"><strong>Evidence:</strong> {{ leak.evidence }}</p>
                            <p class="study-leak-fix"><strong>Fix:</strong> {{ leak.fix }}</p>
                          </div>
                        }
                      </div>
                    </div>
                  </div>
                }

                @if (activeTab() === 'moments') {
                  <div class="study-moments-list">
                    @for (moment of report.keyMoments; track (moment.matchId ?? 'cur') + '-' + moment.gameNumber + '-' + moment.turnNumber) {
                      <div class="study-moment-card">
                        <div class="study-moment-header">
                          <div class="study-moment-meta">
                            <span class="meta-pill">G{{ moment.gameNumber }} · Turn {{ moment.turnNumber }}</span>
                            <span class="meta-pill">Roll {{ moment.dice.join('-') }}</span>
                            <span class="meta-pill meta-pill-type">{{ moment.conceptTag }}</span>
                          </div>
                          <span class="study-moment-loss" [class.loss-bad]="moment.equityLoss >= 0.08" [class.loss-mid]="moment.equityLoss < 0.08">
                            -{{ moment.equityLoss.toFixed(3) }}
                          </span>
                        </div>
                        <div class="study-moment-moves">
                          <span>Played: <code>{{ moment.playedNotation }}</code></span>
                          <span class="study-arrow">→</span>
                          <span>Best: <code class="code-best">{{ moment.bestNotation }}</code></span>
                        </div>
                        <p class="study-moment-takeaway">{{ moment.coachTakeaway }}</p>
                        <div class="study-moment-actions">
                          <span class="preview-bar-label">Inspect on board:</span>
                          <button type="button" class="preview-btn" (click)="inspectMoment.emit({ moment, view: 'original' })">Before</button>
                          <button type="button" class="preview-btn" (click)="inspectMoment.emit({ moment, view: 'played' })">Played</button>
                          <button type="button" class="preview-btn" (click)="inspectMoment.emit({ moment, view: 'best' })">Best</button>
                        </div>
                      </div>
                    }
                  </div>
                }

                @if (activeTab() === 'plan') {
                  <div class="study-drills-grid">
                    @for (drill of report.studyPlan; track $index) {
                      <div class="study-drill-card">
                        <div class="study-drill-header">
                          <span class="study-drill-num">Drill {{ $index + 1 }}</span>
                          <span class="meta-pill meta-pill-type">{{ drill.focusArea }}</span>
                        </div>
                        <h4 class="study-drill-title">{{ drill.title }}</h4>
                        <p class="study-drill-desc">{{ drill.drillDescription }}</p>
                        <div class="study-drill-goal"><strong>Goal:</strong> {{ drill.goal }}</div>
                      </div>
                    }
                  </div>
                }

                @if (activeTab() === 'coach') {
                  <div class="study-chat-container">
                    @if (!canAskCoach) {
                      <div class="study-fallback-banner">
                        Interactive follow-up Q&amp;A requires a live Gemini API connection. Set <code>GOOGLE_API_KEY</code> on the backend and regenerate.
                      </div>
                    } @else {
                      <div class="study-quick-prompts">
                        @for (prompt of quickPrompts; track prompt) {
                          <button type="button" class="preview-btn" [disabled]="chatLoading" (click)="askFollowUp.emit(prompt)">{{ prompt }}</button>
                        }
                      </div>
                      <div class="study-chat-messages">
                        @for (msg of chatMessages; track $index) {
                          <div class="study-chat-bubble" [class.bubble-user]="msg.role === 'user'" [class.bubble-coach]="msg.role !== 'user'">
                            <div class="study-chat-role">{{ msg.role === 'user' ? 'You' : 'Coach · ' + formatModel(msg.model ?? '') }}</div>
                            <div class="study-chat-text">{{ msg.text }}</div>
                          </div>
                        }
                        @if (chatLoading) {
                          <div class="study-chat-bubble bubble-coach"><span class="analysis-spinner"></span> Thinking…</div>
                        }
                      </div>
                      @if (chatError) { <div class="analysis-error">{{ chatError }}</div> }
                      <form class="study-chat-form" (ngSubmit)="submitQuestion()">
                        <input type="text" name="question" class="study-chat-input" [(ngModel)]="question" placeholder="Ask your Gemini coach…" [disabled]="chatLoading" />
                        <button type="submit" class="btn btn-primary" [disabled]="chatLoading || !question.trim()">Ask</button>
                      </form>
                    }
                  </div>
                }
              </div>
            </div>
          }
        </div>
      </div>
    }
  `,
})
export class MatchStudyReportModalComponent implements OnChanges {
  @Input() open = false;
  @Input() game: GameState | null = null;
  @Input() report: MatchStudyReportResponse | null = null;
  @Input() loading = false;
  @Input() error: string | null = null;
  @Input() selectedModel: GeminiModelId = 'gemini-4-hydrogen';
  @Input() selectedPlayer: Player = 'WHITE';
  @Input() selectedScope: StudyScopePreset = 'LAST_1';
  @Input() selectedFromDate = '';
  @Input() chatMessages: StudyChatMessage[] = [];
  @Input() chatLoading = false;
  @Input() chatError: string | null = null;

  @Output() modelChange = new EventEmitter<GeminiModelId>();
  @Output() playerChange = new EventEmitter<Player>();
  @Output() scopeChange = new EventEmitter<StudyScopePreset>();
  @Output() fromDateChange = new EventEmitter<string>();
  @Output() generate = new EventEmitter<{ model?: GeminiModelId; player?: Player; scope?: StudyScopePreset; fromDate?: string }>();
  @Output() close = new EventEmitter<void>();
  @Output() inspectMoment = new EventEmitter<{ moment: KeyMoment; view: 'original' | 'played' | 'best' }>();
  @Output() askFollowUp = new EventEmitter<string>();

  readonly countOptions = STUDY_COUNT_OPTIONS;
  readonly dateOptions = STUDY_DATE_OPTIONS;
  readonly activeTab = signal<'trends' | 'overview' | 'moments' | 'plan' | 'coach'>('overview');
  question = '';

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['report'] && this.report) {
      this.activeTab.set(this.report.matchesAnalyzed >= 2 ? 'trends' : 'overview');
    }
  }

  get isMulti(): boolean { return Boolean(this.report && this.report.matchesAnalyzed > 1); }
  get canAskCoach(): boolean { return Boolean(this.report && this.report.provider === 'gemini' && this.report.interactionId); }
  get totalBlunders(): number { return this.report ? this.report.stats.blunderCount + this.report.stats.hugeBlunderCount : 0; }
  get bestPct(): number {
    if (!this.report || this.report.stats.totalTurnsAnalyzed === 0) return 0;
    return Math.round((100 * this.report.stats.bestMoveCount) / this.report.stats.totalTurnsAnalyzed);
  }
  get quickPrompts(): string[] {
    return this.isMulti
      ? ['Why am I slipping in my worsening areas?', 'What improved most across these matches?', 'Give me a weekly practice plan from these trends.']
      : ['What is my single biggest leak from this match?', 'Explain my worst blunder in simple terms.', 'How should I practice to cut my PR in half?'];
  }

  get prChartPath(): string {
    const pts = this.report?.matchTimeline ?? [];
    if (pts.length < 2) return '';
    const maxVal = Math.max(...pts.map((p) => p.estimatedPr), this.report!.stats.estimatedPr, 10) * 1.15;
    return pts
      .map((p, i) => {
        const x = 40 + (i / (pts.length - 1)) * 582;
        const y = 18 + 121 - (p.estimatedPr / Math.max(1, maxVal)) * 121;
        return `${i === 0 ? 'M' : 'L'} ${x.toFixed(1)} ${y.toFixed(1)}`;
      })
      .join(' ');
  }

  get prAvgY(): number {
    const pts = this.report?.matchTimeline ?? [];
    const avg = this.report?.stats.estimatedPr ?? 0;
    const maxVal = Math.max(...pts.map((p) => p.estimatedPr), avg, 10) * 1.15;
    return 18 + 121 - (avg / Math.max(1, maxVal)) * 121;
  }

  get prMaxLabel(): string {
    const pts = this.report?.matchTimeline ?? [];
    const maxVal = Math.max(...pts.map((p) => p.estimatedPr), this.report?.stats.estimatedPr ?? 0, 10) * 1.15;
    return maxVal.toFixed(0);
  }

  formatModel(m: string): string { return formatModelLabel(m); }
  trendPillClass(dir?: string | null): string {
    const d = (dir ?? '').toUpperCase();
    return d === 'IMPROVING' ? 'trend-pill trend-pill-up' : d === 'WORSENING' || d === 'DECLINING' ? 'trend-pill trend-pill-down' : 'trend-pill trend-pill-flat';
  }
  trendPillLabel(dir?: string | null): string {
    const d = (dir ?? '').toUpperCase();
    return d === 'IMPROVING' ? '↓ Improving' : d === 'WORSENING' ? '↑ Worsening' : d === 'DECLINING' ? '↑ Declining' : d === 'STABLE' ? '→ Steady' : 'Baseline';
  }
  severityBadgeClass(sev: string): string {
    const s = sev.toUpperCase();
    return s === 'HIGH' ? 'study-sev-badge sev-high' : s === 'MEDIUM' ? 'study-sev-badge sev-medium' : 'study-sev-badge sev-low';
  }

  selectScope(scope: StudyScopePreset): void {
    this.scopeChange.emit(scope);
    if (scope !== 'FROM_DATE' || this.selectedFromDate) {
      this.generate.emit({ scope, model: this.selectedModel, player: this.selectedPlayer, fromDate: this.selectedFromDate });
    }
  }

  emitGenerate(): void {
    this.generate.emit({ model: this.selectedModel, player: this.selectedPlayer, scope: this.selectedScope, fromDate: this.selectedFromDate });
  }

  submitQuestion(): void {
    const trimmed = this.question.trim();
    if (!trimmed || this.chatLoading) return;
    this.askFollowUp.emit(trimmed);
    this.question = '';
  }

  downloadMarkdown(): void {
    if (!this.report) return;
    const blob = new Blob([buildMarkdownReport(this.report)], { type: 'text/markdown;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `study-report-${this.report.scope.toLowerCase()}-${this.report.analyzedPlayer.toLowerCase()}.md`;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
  }

  @HostListener('document:keydown.escape')
  onEscape(): void { if (this.open && !this.loading) this.close.emit(); }

  onBackdropClick(event: MouseEvent): void {
    if (event.target === event.currentTarget && !this.loading) this.close.emit();
  }
}
