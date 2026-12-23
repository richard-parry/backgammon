import { AfterViewInit, Component, ElementRef, EventEmitter, Input, OnDestroy, OnInit, Output, ViewChild, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  BOARD_THEMES,
  BoardPreview,
  BoardTheme,
  BoardThemeId,
  FullMatchAnalysisResponse,
  MatchSummaryDto,
} from '../models/game.models';
import { GameApiService } from '../services/game-api.service';
import { AnalysisBoardComponent } from './analysis-board.component';
import { MatchAnalysisViewComponent } from './match-analysis-view.component';

const PAGE_SIZE = 20;

const STARTING_BOARD: BoardPreview = {
  points: [-2, 0, 0, 0, 0, 5, 0, 3, 0, 0, 0, -5, 5, 0, 0, 0, -3, 0, -5, 0, 0, 0, 0, 2],
  whiteBar: 0,
  blackBar: 0,
  whiteBorneOff: 0,
  blackBorneOff: 0,
};

function triggerMatDownload(filename: string, content: string): void {
  const blob = new Blob([content], { type: 'text/plain;charset=utf-8' });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = filename;
  document.body.appendChild(link);
  link.click();
  document.body.removeChild(link);
  URL.revokeObjectURL(url);
}

@Component({
  selector: 'app-match-history-page',
  standalone: true,
  imports: [FormsModule, AnalysisBoardComponent, MatchAnalysisViewComponent],
  template: `
    @if (activeAnalysis()) {
      <app-match-analysis-view
        [analysis]="activeAnalysis()!"
        [boardTheme]="boardTheme"
        (close)="activeAnalysis.set(null)"
        (toggleStar)="handleToggleStar(activeAnalysis()!.matchId)"
        (downloadMat)="handleDownloadMat(activeAnalysis()!.matchId)"
      />
    } @else {
      <div class="match-history-page">
        <div class="mh-sidebar">
          <div class="mh-filters">
            <button
              type="button"
              class="mh-star-filter"
              [class.active]="starredOnly()"
              (click)="toggleStarFilter()"
              [title]="starredOnly() ? 'Showing starred matches only' : 'Filter starred matches'"
            >
              {{ starredOnly() ? '★' : '☆' }}
            </button>

            <select
              class="mh-select"
              [ngModel]="lengthFilter()"
              (ngModelChange)="onLengthFilterChange($event)"
              aria-label="Filter by match length"
            >
              <option value="ALL">Length</option>
              @for (len of availableLengths(); track len) {
                <option [value]="'' + len">{{ len }} pt</option>
              }
            </select>

            <select
              class="mh-select"
              [ngModel]="typeFilter()"
              (ngModelChange)="onTypeFilterChange($event)"
              aria-label="Filter by match source"
            >
              <option value="ALL">Source</option>
              <option value="IMPORTED">Imported</option>
              <option value="ONE_PLAYER">vs CPU</option>
              <option value="TWO_PLAYER">Local 2P</option>
            </select>
          </div>

          @if (error()) {
            <div class="mh-error" role="alert">
              <span>{{ error() }}</span>
              <button type="button" class="btn error-action-btn" (click)="fetchPage(0, true)">Retry</button>
            </div>
          }

          @if (analysisError()) {
            <div class="mh-error" role="alert">
              <span>{{ analysisError() }}</span>
              <button type="button" class="btn error-action-btn" (click)="analysisError.set(null)">Dismiss</button>
            </div>
          }

          <div class="mh-list" #listRef (scroll)="onListScroll($event)">
            @if (loadingInitial()) {
              <div class="mh-empty">Loading matches…</div>
            } @else if (matches().length === 0) {
              <div class="mh-empty">
                {{
                  !hasActiveFilter && totalElements() === 0
                    ? 'No saved matches with moves yet. Play a match or import a Jellyfish .mat file to analyze it here.'
                    : 'No matches match the current filters.'
                }}
              </div>
            } @else {
              @for (m of matches(); track m.id) {
                <div
                  role="button"
                  tabindex="0"
                  class="mh-match-card"
                  [class.loading]="analysisLoadingId() === m.id"
                  (click)="handleOpenMatch(m)"
                  (keydown.enter)="handleOpenMatch(m)"
                >
                  <div class="mh-card-rows">
                    <div class="mh-card-row">
                      <span class="mh-score-box" [class.winner]="isTopWinner(m)">{{ topScore(m) }}</span>
                      <span class="mh-pr-badge" [class]="prToneClass(topPr(m))"><span class="mh-pr-gem">◆</span>{{ formatPr(topPr(m)) }}</span>
                      <span class="mh-player-name">{{ topName(m) }}</span>
                    </div>
                    <div class="mh-card-row">
                      <span class="mh-score-box" [class.winner]="isBottomWinner(m)">{{ bottomScore(m) }}</span>
                      <span class="mh-pr-badge" [class]="prToneClass(bottomPr(m))"><span class="mh-pr-gem">◆</span>{{ formatPr(bottomPr(m)) }}</span>
                      <span class="mh-player-name">{{ bottomName(m) }}</span>
                    </div>
                  </div>
                  <div class="mh-card-actions">
                    @if (analysisLoadingId() === m.id) {
                      <span class="analysis-spinner mh-card-spinner" aria-label="Analyzing match"></span>
                    } @else {
                      <button
                        type="button"
                        class="mh-icon-action"
                        [class.starred]="m.starred"
                        (click)="$event.stopPropagation(); handleToggleStar(m.id)"
                      >
                        {{ m.starred ? '★' : '☆' }}
                      </button>
                      <button
                        type="button"
                        class="mh-icon-action"
                        (click)="$event.stopPropagation(); handleDownloadMat(m.id)"
                        title="Download Jellyfish .mat"
                      >
                        ↓
                      </button>
                    }
                  </div>
                </div>
              }

              @if (loadingMore()) {
                <div class="mh-loading-more">
                  <span class="analysis-spinner mh-card-spinner" aria-hidden="true"></span>
                  <span>Loading more matches…</span>
                </div>
              }
              <div #sentinelRef class="mh-scroll-sentinel" aria-hidden="true"></div>
            }
          </div>
        </div>

        <div class="mh-preview-pane">
          <app-analysis-board
            [board]="startingBoard"
            [boardTheme]="boardTheme"
            [showScoreColumn]="false"
            [showPips]="false"
            [showPointNumbers]="false"
            [showCube]="false"
          >
            <div class="mh-change-board-wrap">
              <button type="button" class="mh-change-board-btn" (click)="themePickerOpen.set(!themePickerOpen())">
                ↻ Change Board
              </button>
              @if (themePickerOpen()) {
                <div class="mh-theme-popover" role="menu">
                  @for (t of boardThemes; track t.id) {
                    <button
                      type="button"
                      class="mh-theme-option"
                      [class.active]="t.id === boardTheme.id"
                      (click)="boardThemeChange.emit(t.id); themePickerOpen.set(false)"
                    >
                      <span class="mh-theme-dot" [style.backgroundColor]="t.felt" [style.borderColor]="t.frame"></span>
                      <span>{{ t.name }}</span>
                    </button>
                  }
                </div>
              }
            </div>
          </app-analysis-board>
        </div>
      </div>
    }
  `,
})
export class MatchHistoryPageComponent implements OnInit, AfterViewInit, OnDestroy {
  @ViewChild('listRef') listRef?: ElementRef<HTMLDivElement>;
  @ViewChild('sentinelRef') sentinelRef?: ElementRef<HTMLDivElement>;

  @Input({ required: true }) boardTheme!: BoardTheme;
  @Input() authUsername = '';
  @Output() boardThemeChange = new EventEmitter<BoardThemeId>();

  private readonly gameApi = inject(GameApiService);

  readonly startingBoard = STARTING_BOARD;
  readonly boardThemes = BOARD_THEMES;
  readonly matches = signal<MatchSummaryDto[]>([]);
  readonly availableLengths = signal<number[]>([]);
  readonly totalElements = signal(0);
  readonly hasMore = signal(false);
  readonly loadingInitial = signal(true);
  readonly loadingMore = signal(false);
  readonly error = signal<string | null>(null);
  readonly starredOnly = signal(false);
  readonly lengthFilter = signal('ALL');
  readonly typeFilter = signal('ALL');
  readonly themePickerOpen = signal(false);
  readonly activeAnalysis = signal<FullMatchAnalysisResponse | null>(null);
  readonly analysisLoadingId = signal<string | null>(null);
  readonly analysisError = signal<string | null>(null);

  private currentPage = 0;
  private requestNonce = 0;
  private observer?: IntersectionObserver;

  get hasActiveFilter(): boolean {
    return this.starredOnly() || this.lengthFilter() !== 'ALL' || this.typeFilter() !== 'ALL';
  }

  ngOnInit(): void {
    void this.fetchPage(0, true);
  }

  ngAfterViewInit(): void {
    this.setupObserver();
  }

  ngOnDestroy(): void {
    this.observer?.disconnect();
  }

  toggleStarFilter(): void {
    this.starredOnly.update((v) => !v);
    void this.fetchPage(0, true);
  }

  onLengthFilterChange(val: string): void {
    this.lengthFilter.set(val);
    void this.fetchPage(0, true);
  }

  onTypeFilterChange(val: string): void {
    this.typeFilter.set(val);
    void this.fetchPage(0, true);
  }

  async fetchPage(targetPage: number, replace: boolean): Promise<void> {
    const nonce = replace ? ++this.requestNonce : this.requestNonce;
    if (replace) {
      this.loadingInitial.set(true);
      this.loadingMore.set(false);
      this.error.set(null);
    } else {
      if (this.loadingMore()) return;
      this.loadingMore.set(true);
    }

    try {
      const result = await this.gameApi.listMatchHistoryPage({
        page: targetPage,
        size: PAGE_SIZE,
        hasMoves: true,
        starred: this.starredOnly() ? true : undefined,
        matchLength: this.lengthFilter() !== 'ALL' ? Number(this.lengthFilter()) : undefined,
        source: this.typeFilter() !== 'ALL' ? this.typeFilter() : undefined,
      });
      if (this.requestNonce !== nonce) return;
      this.currentPage = result.page;
      this.totalElements.set(result.totalElements);
      this.hasMore.set(result.hasMore);
      this.availableLengths.set(result.availableMatchLengths);

      if (replace) {
        this.matches.set(result.items);
        if (this.listRef) this.listRef.nativeElement.scrollTop = 0;
      } else {
        this.matches.update((prev) => {
          const seen = new Set(prev.map((m) => m.id));
          return [...prev, ...result.items.filter((item) => !seen.has(item.id))];
        });
      }
      window.setTimeout(() => this.setupObserver(), 0);
    } catch (err) {
      if (this.requestNonce === nonce) {
        this.error.set(err instanceof Error ? err.message : 'Failed to load match history');
      }
    } finally {
      if (this.requestNonce === nonce) {
        if (replace) this.loadingInitial.set(false);
        else this.loadingMore.set(false);
      }
    }
  }

  onListScroll(event: Event): void {
    if (!this.hasMore() || this.loadingInitial() || this.loadingMore()) return;
    const el = event.currentTarget as HTMLDivElement;
    if (el.scrollHeight - el.scrollTop - el.clientHeight < 180) {
      void this.fetchPage(this.currentPage + 1, false);
    }
  }

  async handleOpenMatch(match: MatchSummaryDto): Promise<void> {
    this.analysisLoadingId.set(match.id);
    this.analysisError.set(null);
    try {
      const result = await this.gameApi.getFullMatchAnalysis(match.id, 0);
      this.activeAnalysis.set(result);
      this.matches.update((prev) =>
        prev.map((m) =>
          m.id === match.id ? { ...m, whitePr: result.whiteStats.pr, blackPr: result.blackStats.pr } : m,
        ),
      );
    } catch (err) {
      this.analysisError.set(err instanceof Error ? err.message : 'Failed to analyze match');
    } finally {
      this.analysisLoadingId.set(null);
    }
  }

  async handleToggleStar(matchId: string): Promise<void> {
    try {
      const updated = await this.gameApi.toggleMatchStar(matchId);
      this.matches.update((prev) =>
        this.starredOnly() && !updated.starred
          ? prev.filter((m) => m.id !== matchId)
          : prev.map((m) => (m.id === matchId ? { ...m, starred: updated.starred } : m)),
      );
      if (this.starredOnly() && !updated.starred) {
        this.totalElements.update((v) => Math.max(0, v - 1));
      }
      this.activeAnalysis.update((prev) =>
        prev && prev.matchId === matchId ? { ...prev, starred: updated.starred } : prev,
      );
    } catch (err) {
      this.error.set(err instanceof Error ? err.message : 'Failed to update star status');
    }
  }

  async handleDownloadMat(matchId: string): Promise<void> {
    try {
      const { filename, content } = await this.gameApi.exportHistoricalMatchMat(matchId);
      triggerMatDownload(filename, content);
    } catch (err) {
      this.error.set(err instanceof Error ? err.message : 'Failed to download .mat file');
    }
  }

  topName(m: MatchSummaryDto): string { return m.userPerspective === 'BLACK' ? m.player2Name : m.player1Name; }
  bottomName(m: MatchSummaryDto): string { return m.userPerspective === 'BLACK' ? m.player1Name : m.player2Name; }
  topScore(m: MatchSummaryDto): number { return m.userPerspective === 'BLACK' ? m.blackScore : m.whiteScore; }
  bottomScore(m: MatchSummaryDto): number { return m.userPerspective === 'BLACK' ? m.whiteScore : m.blackScore; }
  topPr(m: MatchSummaryDto): number | null { return m.userPerspective === 'BLACK' ? m.blackPr : m.whitePr; }
  bottomPr(m: MatchSummaryDto): number | null { return m.userPerspective === 'BLACK' ? m.whitePr : m.blackPr; }
  isTopWinner(m: MatchSummaryDto): boolean { return m.winner !== null && (m.userPerspective === 'BLACK' ? m.winner === 'BLACK' : m.winner === 'WHITE'); }
  isBottomWinner(m: MatchSummaryDto): boolean { return m.winner !== null && (m.userPerspective === 'BLACK' ? m.winner === 'WHITE' : m.winner === 'BLACK'); }

  formatPr(pr: number | null | undefined): string {
    if (pr === null || pr === undefined || Number.isNaN(pr)) return '—';
    return pr < 10 ? pr.toFixed(1) : String(Math.round(pr));
  }

  prToneClass(pr: number | null | undefined): string {
    if (pr === null || pr === undefined || Number.isNaN(pr)) return 'pr-none';
    if (pr < 8) return 'pr-elite';
    if (pr < 14) return 'pr-strong';
    if (pr < 22) return 'pr-mid';
    return 'pr-high';
  }

  private setupObserver(): void {
    this.observer?.disconnect();
    const root = this.listRef?.nativeElement;
    const sentinel = this.sentinelRef?.nativeElement;
    if (!root || !sentinel || !this.hasMore() || typeof IntersectionObserver === 'undefined') return;
    this.observer = new IntersectionObserver(
      (entries) => {
        if (entries.some((e) => e.isIntersecting) && !this.loadingMore()) {
          void this.fetchPage(this.currentPage + 1, false);
        }
      },
      { root, rootMargin: '160px' },
    );
    this.observer.observe(sentinel);
  }
}
