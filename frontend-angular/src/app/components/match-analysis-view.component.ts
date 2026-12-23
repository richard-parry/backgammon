import { Component, EventEmitter, HostListener, Input, OnInit, Output, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  AnalyzedMoveEntry,
  BoardTheme,
  CandidateMoveDto,
  FullMatchAnalysisResponse,
  MoveOption,
  Player,
} from '../models/game.models';
import { GameApiService } from '../services/game-api.service';
import { AnalysisBoardComponent } from './analysis-board.component';

const MINI_PIP_LAYOUTS: Record<number, number[]> = {
  1: [4],
  2: [0, 8],
  3: [0, 4, 8],
  4: [0, 2, 6, 8],
  5: [0, 2, 4, 6, 8],
  6: [0, 2, 3, 5, 6, 8],
};

@Component({
  selector: 'app-match-analysis-view',
  standalone: true,
  imports: [FormsModule, AnalysisBoardComponent],
  template: `
    <div class="match-analysis-view">
      <div class="ma-topbar">
        <div class="ma-topbar-left">
          <button type="button" class="btn ma-back-btn" (click)="close.emit()">← Match History</button>
          <span class="ma-match-badge">
            {{ analysis.matchLength }} pt match · {{ analysis.whiteStats.name }} {{ analysis.whiteScore }}–{{ analysis.blackScore }} {{ analysis.blackStats.name }}
          </span>
        </div>
        <div class="ma-topbar-right">
          <button type="button" class="btn ma-icon-btn" (click)="flipped.set(!flipped())">⇅ Flip</button>
          <button type="button" class="ma-close-btn" (click)="close.emit()" aria-label="Close match analysis">×</button>
        </div>
      </div>

      <div class="ma-layout">
        <aside class="ma-sidebar">
          <div class="ma-card ma-moves-card">
            <div class="ma-filter-row">
              <select class="ma-dropdown" [ngModel]="viewFilter()" (ngModelChange)="onViewFilterChange($event)">
                <option value="quick">Quick Analysis ({{ userQuickMoves.length }})</option>
                @for (g of analysis.games; track g.gameNumber) {
                  <option [value]="'game-' + g.gameNumber">
                    Game {{ g.gameNumber }} ({{ g.startWhiteScore }}-{{ g.startBlackScore }})
                  </option>
                }
                <option value="opp-quick">Opp. Quick Analysis ({{ oppQuickMoves.length }})</option>
              </select>
              <button type="button" class="ma-square-btn" (click)="infoOpen.set(!infoOpen())">i</button>
              <button type="button" class="ma-square-btn ma-star-btn" [class.starred]="analysis.starred" (click)="toggleStar.emit()">
                {{ analysis.starred ? '★' : '☆' }}
              </button>
            </div>

            <div class="ma-players-bar">
              <div class="ma-player-chip">
                <span class="dot" [class.dot-white]="userPlayer === 'WHITE'" [class.dot-black]="userPlayer === 'BLACK'"></span>
                <span class="ma-player-name">{{ userStats.name }}</span>
                <span class="ma-player-pr">{{ userStats.pr.toFixed(1) }}</span>
              </div>
              <div class="ma-player-chip">
                <span class="dot" [class.dot-white]="oppPlayer === 'WHITE'" [class.dot-black]="oppPlayer === 'BLACK'"></span>
                <span class="ma-player-name">{{ oppStats.name }}</span>
                <span class="ma-player-pr">{{ oppStats.pr.toFixed(1) }}</span>
              </div>
            </div>

            <div class="ma-move-list" role="listbox">
              @if (filteredMoves.length === 0) {
                <div class="ma-empty-moves">No mistakes or blunders found! Switch to Game 1 to browse all moves.</div>
              } @else {
                @for (move of filteredMoves; track move.id) {
                  <button
                    type="button"
                    role="option"
                    class="ma-move-row"
                    [class.active]="move.id === selectedMoveId()"
                    [attr.aria-selected]="move.id === selectedMoveId()"
                    (click)="selectMove(move.id)"
                  >
                    <span class="ma-move-left">
                      @if (move.kind === 'CHECKER' && move.dice.length >= 2) {
                        <span class="ma-mini-dice">
                          <span class="ma-mini-die" [class.ma-mini-die-white]="move.player === 'WHITE'" [class.ma-mini-die-black]="move.player === 'BLACK'">
                            @for (c of cells; track c) { <span class="ma-mini-pip" [class.on]="hasPip(move.dice[0], c)"></span> }
                          </span>
                          <span class="ma-mini-die" [class.ma-mini-die-white]="move.player === 'WHITE'" [class.ma-mini-die-black]="move.player === 'BLACK'">
                            @for (c of cells; track c) { <span class="ma-mini-pip" [class.on]="hasPip(move.dice[1], c)"></span> }
                          </span>
                        </span>
                      } @else {
                        <span class="ma-cube-pill" [class.cube-pill-white]="move.player === 'WHITE'" [class.cube-pill-black]="move.player === 'BLACK'">
                          {{ move.kind === 'DOUBLE' ? (move.cubeValue || 1) * 2 + '×' : move.kind }}
                        </span>
                      }
                      <span class="ma-move-notation">{{ move.playedNotation }}</span>
                    </span>
                    <span class="ma-move-right">
                      @if (severityDotClass(move); as cls) { <span class="ma-severity-dot" [class]="cls"></span> }
                    </span>
                  </button>
                }
              }
            </div>
          </div>

          <div class="ma-card ma-eval-card">
            @if (!selectedMove) {
              <div class="ma-empty-eval">Select a move to inspect GNU Backgammon evaluation.</div>
            } @else if (evalTab() === 'checker') {
              <div class="ma-candidates">
                @if (selectedMove.kind !== 'CHECKER') {
                  <div class="ma-empty-eval">This is a cube decision. Switch to the Cube tab to view equity analysis.</div>
                } @else if (selectedMove.topMoves.length === 0) {
                  <div class="ma-empty-eval">{{ selectedMove.forcedMove ? 'Cannot move (forced pass).' : 'No candidate moves available.' }}</div>
                } @else {
                  @for (cand of selectedMove.topMoves; track cand.rank + '-' + cand.notation) {
                    <button
                      type="button"
                      class="ma-cand-row"
                      [class.selected]="isCandidateActive(cand)"
                      (click)="selectedCandidateIdx.set($index)"
                    >
                      <div class="ma-cand-top">
                        <span class="ma-cand-title">
                          @if (cand.isPlayed) {
                            <span class="ma-cand-dot" [class]="candidateSeverityClass(cand)"></span>
                          } @else {
                            <span class="ma-cand-rank">{{ cand.rank }}</span>
                          }
                          <span class="ma-cand-notation">{{ cand.notation }}</span>
                          @if (cand.isPlayed) { <span class="ma-played-icon">●</span> }
                        </span>
                        <span class="ma-cand-eq">{{ cand.rank === 1 ? formatEq(cand.equity) : formatDiff(cand.equityDiff) }}</span>
                      </div>
                      <div class="ma-cand-probs">
                        <span>{{ formatPct(cand.winProb) }} (G:{{ formatPct(cand.gammonProb) }} B:{{ formatPct(cand.backgammonProb) }})</span>
                        <span>{{ formatPct(cand.loseProb) }} (G:{{ formatPct(cand.loseGammonProb) }} B:{{ formatPct(cand.loseBackgammonProb) }})</span>
                      </div>
                    </button>
                  }
                }
              </div>
            } @else {
              <div class="ma-cube-eval">
                <div class="ma-cube-header">
                  <span class="ma-cube-badge">{{ selectedMove.cubeAnalysis.proposedCubeValue }}</span>
                  <span class="ma-cube-status">
                    {{ selectedMove.cubeAnalysis.cubeAvailable ? selectedMove.cubeAnalysis.bestAction : (selectedMove.cubeAnalysis.unavailableReason ?? 'Cube unavailable') }}
                  </span>
                </div>
                <div class="ma-cube-options">
                  @for (opt of selectedMove.cubeAnalysis.options; track opt.action) {
                    <div class="ma-cube-opt" [class.played]="opt.isPlayed" [class.best]="opt.isBest">
                      <span class="ma-cube-opt-label">{{ opt.label }} @if (opt.isPlayed) { <span class="ma-played-icon">●</span> }</span>
                      <span class="ma-cube-opt-eq"><strong>{{ formatEq(opt.equity) }}</strong></span>
                    </div>
                  }
                </div>
              </div>
            }

            <div class="ma-toolbar">
              <div class="ma-tab-toggle">
                <button type="button" class="ma-tab-btn" [class.active]="evalTab() === 'checker'" (click)="evalTab.set('checker')">Checker</button>
                <button type="button" class="ma-tab-btn" [class.active]="evalTab() === 'cube'" (click)="evalTab.set('cube')">Cube</button>
              </div>
              <div class="ma-tool-actions">
                <button type="button" class="ma-coach-btn" [class.active]="coachOpen()" (click)="handleToggleCoach()" [disabled]="!selectedMove">
                  {{ turnDetailLoading() && coachOpen() ? '…' : 'COACH' }}
                </button>
                <button type="button" class="ma-mini-tool-btn" [class.active]="selectedMove && selectedMove.plies >= 1" (click)="handleTogglePly()" [disabled]="!selectedMove || turnDetailLoading()">
                  {{ selectedMove ? selectedMove.plies + 'P' : '0P' }}
                </button>
                <button type="button" class="ma-mini-tool-btn" [class.active]="showArrows()" (click)="showArrows.set(!showArrows())">⤢</button>
              </div>
            </div>
          </div>
        </aside>

        <main class="ma-main">
          @if (selectedMove) {
            <app-analysis-board
              [board]="selectedMove.boardBefore"
              [boardTheme]="boardTheme"
              [matchLength]="analysis.matchLength"
              [whiteScore]="selectedMove.whiteScore"
              [blackScore]="selectedMove.blackScore"
              [whitePipCount]="selectedMove.whitePipCount"
              [blackPipCount]="selectedMove.blackPipCount"
              [cubeValue]="selectedMove.cubeValue"
              [cubeOwner]="selectedMove.cubeOwner"
              [crawfordGame]="selectedMove.crawfordGame"
              [activePlayer]="selectedMove.player"
              [dice]="selectedMove.dice"
              [showDice]="evalTab() === 'checker' && selectedMove.kind === 'CHECKER'"
              [arrowMoves]="arrowMoves"
              [arrowTone]="arrowTone"
              [showArrows]="showArrows() && evalTab() === 'checker'"
              [flipped]="flipped()"
            />

            <div class="ma-bottom-bar">
              <button type="button" class="ma-nav-btn" (click)="stepMove(-1)" [disabled]="curIdx <= 0">‹</button>
              <button type="button" class="ma-summary-pill" [class.active]="selectedMove.kind === 'CHECKER' && selectedCandidateIdx() === playedIdx" (click)="selectPlayed()">
                <span class="ma-summary-left">
                  <span class="ma-severity-dot" [class]="severityDotClass(selectedMove) ?? 'ma-dot-best'"></span>
                  <span class="ma-summary-notation">{{ selectedMove.playedNotation }}</span>
                  <span class="ma-pill-tag">PLAYED</span>
                </span>
                <span class="ma-summary-val">{{ formatDiff(-Math.max(0, selectedMove.equityLoss)) }}</span>
              </button>
              <button type="button" class="ma-summary-pill ma-summary-best" [class.active]="selectedMove.kind === 'CHECKER' && selectedCandidateIdx() === bestIdx" (click)="selectBest()">
                <span class="ma-summary-left">
                  <span class="ma-severity-dot ma-dot-best"></span>
                  <span class="ma-summary-notation">{{ selectedMove.bestNotation }}</span>
                  <span class="ma-pill-tag tag-best">BEST</span>
                </span>
                <span class="ma-summary-val">{{ bestSummaryEq }}</span>
              </button>
              <button type="button" class="ma-nav-btn" (click)="stepMove(1)" [disabled]="curIdx < 0 || curIdx >= filteredMoves.length - 1">›</button>
            </div>

            @if (coachOpen()) {
              <div class="ma-coach-panel">
                <div class="ma-coach-header">
                  <strong>GNU Backgammon Coach</strong>
                  <span class="ma-coach-meta">G{{ selectedMove.gameNumber }} · {{ selectedMove.player }} · {{ selectedMove.plies }}-ply</span>
                </div>
                @if (turnDetailLoading()) {
                  <div class="ma-coach-loading">Generating detailed coaching explanation…</div>
                } @else if (turnDetailError()) {
                  <div class="ma-coach-error">{{ turnDetailError() }}</div>
                } @else if (selectedMove.explanation) {
                  <div class="ma-coach-body">
                    <p class="ma-coach-summary">{{ selectedMove.explanation.summary }}</p>
                    <div class="simple-trio">
                      <div class="simple-card"><div class="simple-card-title">Race</div><p>{{ selectedMove.explanation.simple.race }}</p></div>
                      <div class="simple-card"><div class="simple-card-title">Board</div><p>{{ selectedMove.explanation.simple.board }}</p></div>
                      <div class="simple-card"><div class="simple-card-title">Threat</div><p>{{ selectedMove.explanation.simple.threat }}</p></div>
                    </div>
                    @if (selectedMove.explanation.coachTip) {
                      <div class="coach-tip"><strong>Coach Tip:</strong> {{ selectedMove.explanation.coachTip }}</div>
                    }
                  </div>
                }
              </div>
            }
          }
        </main>
      </div>

      @if (infoOpen()) {
        <div class="modal-backdrop" (click)="infoOpen.set(false)">
          <div class="ma-info-modal" (click)="$event.stopPropagation()" role="dialog">
            <div class="ma-info-header">
              <h3>Match Summary</h3>
              <button type="button" class="ma-close-btn" (click)="infoOpen.set(false)">×</button>
            </div>
            <div class="ma-info-grid">
              @for (st of [analysis.whiteStats, analysis.blackStats]; track st.player) {
                <div class="ma-info-player">
                  <div class="ma-info-player-head">
                    <span class="dot" [class.dot-white]="st.player === 'WHITE'" [class.dot-black]="st.player === 'BLACK'"></span>
                    <strong>{{ st.name }}</strong>
                    @if (st.elo) { <span class="ma-info-elo">Elo {{ st.elo }}</span> }
                  </div>
                  <div class="ma-info-pr">{{ st.pr.toFixed(1) }} PR <span>({{ st.skillTier }})</span></div>
                  <div class="ma-info-stats">
                    <div>Checker moves: <strong>{{ st.totalCheckerMoves }}</strong></div>
                    <div>Best moves: <strong>{{ st.bestMoves }}</strong></div>
                    <div>Mistakes / Blunders: <strong>{{ st.mistakes }} / {{ st.blunders }}</strong></div>
                    <div>Cube decisions: <strong>{{ st.cubeDecisions }}</strong></div>
                  </div>
                </div>
              }
            </div>
            <div class="ma-info-footer">
              <span class="ma-info-meta">Analyzed in {{ analysis.durationMs }}ms · {{ analysis.games.length }} games</span>
              <button type="button" class="btn btn-primary" (click)="downloadMat.emit()">Download .mat</button>
            </div>
          </div>
        </div>
      }
    </div>
  `,
})
export class MatchAnalysisViewComponent implements OnInit {
  @Input({ required: true }) analysis!: FullMatchAnalysisResponse;
  @Input({ required: true }) boardTheme!: BoardTheme;

  @Output() close = new EventEmitter<void>();
  @Output() toggleStar = new EventEmitter<void>();
  @Output() downloadMat = new EventEmitter<void>();

  private readonly gameApi = inject(GameApiService);
  readonly Math = Math;
  readonly cells = [0, 1, 2, 3, 4, 5, 6, 7, 8];

  readonly viewFilter = signal('quick');
  readonly evalTab = signal<'checker' | 'cube'>('checker');
  readonly showArrows = signal(true);
  readonly flipped = signal(false);
  readonly coachOpen = signal(false);
  readonly infoOpen = signal(false);
  readonly selectedMoveId = signal<string | null>(null);
  readonly selectedCandidateIdx = signal<number | null>(null);
  readonly turnDetailCache = signal<Record<string, AnalyzedMoveEntry>>({});
  readonly turnDetailLoading = signal(false);
  readonly turnDetailError = signal<string | null>(null);

  ngOnInit(): void {
    this.flipped.set(this.analysis.userPerspective === 'BLACK');
    const filter =
      this.userQuickMoves.length > 0
        ? 'quick'
        : this.analysis.games.length > 0
          ? `game-${this.analysis.games[0].gameNumber}`
          : 'quick';
    this.viewFilter.set(filter);
    const list = this.filteredMoves;
    this.selectedMoveId.set(list.length > 0 ? list[0].id : null);
    if (list.length > 0) this.evalTab.set(list[0].kind === 'CHECKER' ? 'checker' : 'cube');
  }

  get userPlayer(): Player { return this.analysis.userPerspective; }
  get oppPlayer(): Player { return this.userPlayer === 'WHITE' ? 'BLACK' : 'WHITE'; }
  get userStats() { return this.userPlayer === 'WHITE' ? this.analysis.whiteStats : this.analysis.blackStats; }
  get oppStats() { return this.oppPlayer === 'WHITE' ? this.analysis.whiteStats : this.analysis.blackStats; }

  get allMoves(): AnalyzedMoveEntry[] {
    const out: AnalyzedMoveEntry[] = [];
    for (const g of this.analysis.games) out.push(...g.moves);
    return out;
  }

  get userQuickMoves(): AnalyzedMoveEntry[] {
    return this.allMoves.filter((m) => m.player === this.userPlayer && (m.isMistake || m.isBlunder));
  }

  get oppQuickMoves(): AnalyzedMoveEntry[] {
    return this.allMoves.filter((m) => m.player === this.oppPlayer && (m.isMistake || m.isBlunder));
  }

  get filteredMoves(): AnalyzedMoveEntry[] {
    const vf = this.viewFilter();
    if (vf === 'quick') return this.userQuickMoves;
    if (vf === 'opp-quick') return this.oppQuickMoves;
    const match = /^game-(\d+)$/.exec(vf);
    if (match) {
      const g = this.analysis.games.find((x) => x.gameNumber === Number(match[1]));
      return g ? g.moves : [];
    }
    return this.allMoves;
  }

  get baseMove(): AnalyzedMoveEntry | null {
    return this.filteredMoves.find((m) => m.id === this.selectedMoveId()) ?? null;
  }

  get selectedMove(): AnalyzedMoveEntry | null {
    const base = this.baseMove;
    if (!base) return null;
    return this.turnDetailCache()[base.id] ?? base;
  }

  get curIdx(): number {
    return this.filteredMoves.findIndex((m) => m.id === this.selectedMoveId());
  }

  get activeCandidate(): CandidateMoveDto | null {
    const move = this.selectedMove;
    if (!move || move.kind !== 'CHECKER' || move.topMoves.length === 0) return null;
    const idx = this.selectedCandidateIdx();
    if (idx !== null && move.topMoves[idx]) return move.topMoves[idx];
    return move.playedMove ?? move.topMoves[0];
  }

  get arrowMoves(): MoveOption[] {
    if (this.evalTab() !== 'checker' || !this.selectedMove || this.selectedMove.kind !== 'CHECKER') return [];
    return this.activeCandidate?.moves ?? [];
  }

  get arrowTone(): 'best' | 'mistake' | 'blunder' {
    const cand = this.activeCandidate;
    if (!cand) return 'best';
    if (cand.rank === 1 || cand.equityDiff > -0.04) return 'best';
    if (cand.equityDiff <= -0.08) return 'blunder';
    return 'mistake';
  }

  get playedIdx(): number {
    return this.selectedMove ? this.selectedMove.topMoves.findIndex((c) => c.isPlayed) : -1;
  }

  get bestIdx(): number {
    return this.selectedMove ? this.selectedMove.topMoves.findIndex((c) => c.rank === 1) : -1;
  }

  get bestSummaryEq(): string {
    const m = this.selectedMove;
    if (!m) return '';
    if (m.bestMove) return this.formatEq(m.bestMove.equity);
    const bestOpt = m.cubeAnalysis.options.find((o) => o.isBest);
    return bestOpt ? this.formatEq(bestOpt.equity) : '';
  }

  onViewFilterChange(val: string): void {
    this.viewFilter.set(val);
    const list = this.filteredMoves;
    if (!list.some((m) => m.id === this.selectedMoveId())) {
      this.selectMove(list.length > 0 ? list[0].id : null);
    }
  }

  selectMove(id: string | null): void {
    this.selectedMoveId.set(id);
    this.selectedCandidateIdx.set(null);
    this.turnDetailError.set(null);
    const move = this.baseMove;
    if (move) this.evalTab.set(move.kind === 'CHECKER' ? 'checker' : 'cube');
  }

  stepMove(delta: number): void {
    const list = this.filteredMoves;
    if (list.length === 0) return;
    const next = Math.max(0, Math.min(list.length - 1, this.curIdx + delta));
    this.selectMove(list[next].id);
  }

  selectPlayed(): void {
    if (this.selectedMove?.kind === 'CHECKER' && this.playedIdx >= 0) {
      this.evalTab.set('checker');
      this.selectedCandidateIdx.set(this.playedIdx);
    }
  }

  selectBest(): void {
    if (this.selectedMove?.kind === 'CHECKER' && this.bestIdx >= 0) {
      this.evalTab.set('checker');
      this.selectedCandidateIdx.set(this.bestIdx);
    }
  }

  async handleToggleCoach(): Promise<void> {
    const next = !this.coachOpen();
    this.coachOpen.set(next);
    const move = this.selectedMove;
    if (next && move && !move.explanation && !this.turnDetailLoading()) {
      await this.fetchTurnDetail(move, Math.max(move.plies, 1), true);
    }
  }

  async handleTogglePly(): Promise<void> {
    const move = this.selectedMove;
    if (!move || this.turnDetailLoading()) return;
    const nextPlies = move.plies >= 1 ? 0 : 1;
    await this.fetchTurnDetail(move, nextPlies, Boolean(move.explanation) || this.coachOpen());
  }

  private async fetchTurnDetail(move: AnalyzedMoveEntry, plies: number, withExplanation: boolean): Promise<void> {
    this.turnDetailLoading.set(true);
    this.turnDetailError.set(null);
    try {
      const detailed = await this.gameApi.getMatchTurnDetail(
        this.analysis.matchId,
        move.gameNumber,
        move.eventIndex,
        { plies, includeExplanation: withExplanation },
      );
      this.turnDetailCache.update((prev) => ({ ...prev, [move.id]: detailed }));
    } catch (err) {
      this.turnDetailError.set(err instanceof Error ? err.message : 'Failed to load detailed analysis');
    } finally {
      this.turnDetailLoading.set(false);
    }
  }

  @HostListener('document:keydown', ['$event'])
  onKeyDown(e: KeyboardEvent): void {
    if (e.target instanceof HTMLInputElement || e.target instanceof HTMLSelectElement) return;
    if (e.key === 'ArrowDown') {
      e.preventDefault();
      this.stepMove(1);
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      this.stepMove(-1);
    } else if (e.key === 'Escape' && this.infoOpen()) {
      this.infoOpen.set(false);
    }
  }

  hasPip(val: number, cell: number): boolean { return (MINI_PIP_LAYOUTS[val] ?? MINI_PIP_LAYOUTS[1]).includes(cell); }
  severityDotClass(entry: { isBlunder: boolean; isMistake: boolean }): string | null {
    return entry.isBlunder ? 'ma-dot-blunder' : entry.isMistake ? 'ma-dot-mistake' : null;
  }
  candidateSeverityClass(cand: CandidateMoveDto): string {
    if (cand.rank === 1 || cand.equityDiff > -0.04) return 'ma-dot-best';
    return cand.equityDiff <= -0.08 ? 'ma-dot-blunder' : 'ma-dot-mistake';
  }
  isCandidateActive(cand: CandidateMoveDto): boolean {
    const a = this.activeCandidate;
    return Boolean(a && a.rank === cand.rank && a.notation === cand.notation);
  }
  formatEq(value: number): string {
    const r = Math.abs(value) < 0.0005 ? 0 : value;
    return `${r >= 0 ? '+' : ''}${r.toFixed(3)}`;
  }
  formatDiff(value: number): string {
    const r = Math.abs(value) < 0.0005 ? 0 : value;
    return `(${r === 0 ? '-0.000' : (r > 0 ? `+${r.toFixed(3)}` : r.toFixed(3))})`;
  }
  formatPct(prob: number): string { return `${(prob * 100).toFixed(1)}%`; }
}
