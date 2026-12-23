import { AfterViewInit, Component, ElementRef, Input, OnChanges, OnDestroy, ViewChild, signal } from '@angular/core';
import {
  BAR_POINT,
  BEAR_OFF_POINT,
  BoardPreview,
  BoardTheme,
  MoveOption,
  Player,
} from '../models/game.models';

interface ArrowSegment {
  x1: number;
  y1: number;
  x2: number;
  y2: number;
  key: string;
}

const PIP_LAYOUTS: Record<number, number[]> = {
  1: [4],
  2: [0, 8],
  3: [0, 4, 8],
  4: [0, 2, 6, 8],
  5: [0, 2, 4, 6, 8],
  6: [0, 2, 3, 5, 6, 8],
};

const ARROW_COLORS: Record<'best' | 'mistake' | 'blunder', string> = {
  best: '#22c55e',
  mistake: '#f59e0b',
  blunder: '#ef4444',
};

function mergeChainedMoves(
  moves: MoveOption[],
  board: BoardPreview,
  player: Player | null,
): Array<{ fromPoint: number; toPoint: number }> {
  if (!moves || moves.length === 0) return [];
  const raw = moves.map((m) => ({ fromPoint: m.fromPoint, toPoint: m.toPoint }));
  if (!player) return raw;

  const isOpponentBlot = (pt: number): boolean => {
    if (pt < 0 || pt > 23) return false;
    const val = board.points[pt];
    return player === 'WHITE' ? val === -1 : val === 1;
  };

  const clearedBlots = new Set<number>();
  const chains: Array<{ fromPoint: number; toPoint: number }> = [];
  for (const leg of raw) {
    const idx = chains.findIndex(
      (seg) =>
        seg.toPoint === leg.fromPoint &&
        seg.toPoint >= 0 &&
        seg.toPoint <= 23 &&
        (!isOpponentBlot(seg.toPoint) || clearedBlots.has(seg.toPoint)),
    );
    if (idx >= 0) chains[idx] = { fromPoint: chains[idx].fromPoint, toPoint: leg.toPoint };
    else chains.push({ fromPoint: leg.fromPoint, toPoint: leg.toPoint });
    if (isOpponentBlot(leg.toPoint)) clearedBlots.add(leg.toPoint);
  }
  return chains;
}

@Component({
  selector: 'app-analysis-board',
  standalone: true,
  template: `
    <div
      class="analysis-board-shell"
      [style.--board-frame]="boardTheme.frame"
      [style.--board-bar]="boardTheme.bar"
      [style.--board-bar-selected]="boardTheme.barSelected"
      [style.--board-tray-border]="boardTheme.trayBorder"
      [style.--board-felt]="boardTheme.felt"
      [style.--point-dark]="boardTheme.pointDark"
      [style.--point-light]="boardTheme.pointLight"
    >
      @if (showScoreColumn) {
        <div class="analysis-score-col">
          <div class="analysis-score-card" [class.score-white]="topPlayer === 'WHITE'" [class.score-black]="topPlayer === 'BLACK'">
            <div class="analysis-score-num">{{ topScore }}</div>
            <div class="analysis-score-meta">TO <strong>{{ matchLength }}</strong></div>
          </div>
          <div class="analysis-score-card" [class.score-white]="bottomPlayer === 'WHITE'" [class.score-black]="bottomPlayer === 'BLACK'">
            <div class="analysis-score-meta">TO <strong>{{ matchLength }}</strong></div>
            <div class="analysis-score-num">{{ bottomScore }}</div>
          </div>
        </div>
      }

      <div class="analysis-board-stage" #stageRef>
        <div class="board analysis-board">
          <div class="board-half">
            <div class="point-row">
              @for (pt of topLeftPoints; track pt) {
                <div
                  class="point analysis-point point-top"
                  [class.point-dark]="pt % 2 === 0"
                  [class.point-light]="pt % 2 !== 0"
                  [attr.data-point-idx]="pt"
                  data-is-top="true"
                >
                  @if (showPointNumbers) { <span class="point-number analysis-point-number">{{ formatPointNumber(pt) }}</span> }
                  <div class="checker-stack stack-top">
                    @for (ch of checkerItems(board.points[pt] ?? 0); track $index) {
                      <div class="checker" [class.checker-white]="ch.white" [class.checker-black]="!ch.white">
                        @if (ch.badge) { <span class="checker-badge">{{ ch.badge }}</span> }
                      </div>
                    }
                  </div>
                </div>
              }
            </div>

            @if (showDice && ((activePlayer === 'BLACK' && !flipped) || (activePlayer === 'WHITE' && flipped))) {
              <div class="board-dice-overlay analysis-dice-overlay">
                @for (val of dice.slice(0, 2); track $index) {
                  <div class="graphical-die" [class.die-black]="activePlayer === 'BLACK'" [class.die-white]="activePlayer === 'WHITE'">
                    <div class="pip-grid">
                      @for (c of cells; track c) { <span class="pip" [class.pip-visible]="hasPip(val, c)"></span> }
                    </div>
                  </div>
                }
              </div>
            }

            <div class="point-row">
              @for (pt of bottomLeftPoints; track pt) {
                <div
                  class="point analysis-point point-bottom"
                  [class.point-dark]="pt % 2 === 0"
                  [class.point-light]="pt % 2 !== 0"
                  [attr.data-point-idx]="pt"
                  data-is-top="false"
                >
                  @if (showPointNumbers) { <span class="point-number analysis-point-number">{{ formatPointNumber(pt) }}</span> }
                  <div class="checker-stack stack-bottom">
                    @for (ch of checkerItems(board.points[pt] ?? 0); track $index) {
                      <div class="checker" [class.checker-white]="ch.white" [class.checker-black]="!ch.white">
                        @if (ch.badge) { <span class="checker-badge">{{ ch.badge }}</span> }
                      </div>
                    }
                  </div>
                </div>
              }
            </div>
          </div>

          <div class="bar analysis-bar">
            <div class="bar-cube-slot bar-cube-top">
              @if (showCube && cubeOwner === topPlayer) {
                <div class="analysis-cube analysis-cube-owned"><span>{{ cubeDisplay }}</span></div>
              }
            </div>
            <div class="bar-section analysis-bar-section" [attr.data-bar-side]="topPlayer">
              @if (showPips) { <span class="analysis-pip">{{ topPips }}</span> }
              @for (ch of checkerItems(topPlayer === 'WHITE' ? topBarCount : -topBarCount); track $index) {
                <div class="checker" [class.checker-white]="ch.white" [class.checker-black]="!ch.white"></div>
              }
            </div>
            <div class="bar-middle">
              @if (showCube && cubeOwner === null) {
                <div class="analysis-cube analysis-cube-mid analysis-cube-centered">
                  <span>{{ cubeDisplay }}</span>
                  @if (crawfordGame) { <span class="analysis-cube-cr">CR</span> }
                </div>
              }
            </div>
            <div class="bar-section analysis-bar-section" [attr.data-bar-side]="bottomPlayer">
              @for (ch of checkerItems(bottomPlayer === 'WHITE' ? bottomBarCount : -bottomBarCount); track $index) {
                <div class="checker" [class.checker-white]="ch.white" [class.checker-black]="!ch.white"></div>
              }
              @if (showPips) { <span class="analysis-pip">{{ bottomPips }}</span> }
            </div>
            <div class="bar-cube-slot bar-cube-bottom">
              @if (showCube && cubeOwner === bottomPlayer) {
                <div class="analysis-cube analysis-cube-owned"><span>{{ cubeDisplay }}</span></div>
              }
            </div>
          </div>

          <div class="board-half">
            <div class="point-row">
              @for (pt of topRightPoints; track pt) {
                <div
                  class="point analysis-point point-top"
                  [class.point-dark]="pt % 2 === 0"
                  [class.point-light]="pt % 2 !== 0"
                  [attr.data-point-idx]="pt"
                  data-is-top="true"
                >
                  @if (showPointNumbers) { <span class="point-number analysis-point-number">{{ formatPointNumber(pt) }}</span> }
                  <div class="checker-stack stack-top">
                    @for (ch of checkerItems(board.points[pt] ?? 0); track $index) {
                      <div class="checker" [class.checker-white]="ch.white" [class.checker-black]="!ch.white">
                        @if (ch.badge) { <span class="checker-badge">{{ ch.badge }}</span> }
                      </div>
                    }
                  </div>
                </div>
              }
            </div>

            @if (showDice && ((activePlayer === 'WHITE' && !flipped) || (activePlayer === 'BLACK' && flipped))) {
              <div class="board-dice-overlay analysis-dice-overlay">
                @for (val of dice.slice(0, 2); track $index) {
                  <div class="graphical-die" [class.die-black]="activePlayer === 'BLACK'" [class.die-white]="activePlayer === 'WHITE'">
                    <div class="pip-grid">
                      @for (c of cells; track c) { <span class="pip" [class.pip-visible]="hasPip(val, c)"></span> }
                    </div>
                  </div>
                }
              </div>
            }

            <div class="point-row">
              @for (pt of bottomRightPoints; track pt) {
                <div
                  class="point analysis-point point-bottom"
                  [class.point-dark]="pt % 2 === 0"
                  [class.point-light]="pt % 2 !== 0"
                  [attr.data-point-idx]="pt"
                  data-is-top="false"
                >
                  @if (showPointNumbers) { <span class="point-number analysis-point-number">{{ formatPointNumber(pt) }}</span> }
                  <div class="checker-stack stack-bottom">
                    @for (ch of checkerItems(board.points[pt] ?? 0); track $index) {
                      <div class="checker" [class.checker-white]="ch.white" [class.checker-black]="!ch.white">
                        @if (ch.badge) { <span class="checker-badge">{{ ch.badge }}</span> }
                      </div>
                    }
                  </div>
                </div>
              }
            </div>
          </div>
        </div>

        <div class="bear-off-tray analysis-bear-off">
          <div class="rack-section" [attr.data-bearoff-side]="topPlayer">
            <div class="rack-slot">
              @if (topOffCount > 0 && topOffCount <= 8) {
                <div class="rack-stack">
                  @for (i of range(topOffCount); track i) {
                    <div class="rack-checker" [class.rack-checker-white]="topPlayer === 'WHITE'" [class.rack-checker-black]="topPlayer === 'BLACK'"></div>
                  }
                </div>
              } @else if (topOffCount > 8) {
                <div class="rack-pile">
                  @for (i of pileLayers; track i) {
                    <div class="rack-pile-layer" [class.rack-checker-white]="topPlayer === 'WHITE'" [class.rack-checker-black]="topPlayer === 'BLACK'" [style.transform]="'translateY(' + (-i * 4) + 'px)'"></div>
                  }
                  <span class="rack-pile-count" [class.pile-count-white]="topPlayer === 'WHITE'" [class.pile-count-black]="topPlayer === 'BLACK'">{{ topOffCount }}</span>
                </div>
              }
            </div>
          </div>
          <div class="rack-divider"></div>
          <div class="rack-section" [attr.data-bearoff-side]="bottomPlayer">
            <div class="rack-slot">
              @if (bottomOffCount > 0 && bottomOffCount <= 8) {
                <div class="rack-stack">
                  @for (i of range(bottomOffCount); track i) {
                    <div class="rack-checker" [class.rack-checker-white]="bottomPlayer === 'WHITE'" [class.rack-checker-black]="bottomPlayer === 'BLACK'"></div>
                  }
                </div>
              } @else if (bottomOffCount > 8) {
                <div class="rack-pile">
                  @for (i of pileLayers; track i) {
                    <div class="rack-pile-layer" [class.rack-checker-white]="bottomPlayer === 'WHITE'" [class.rack-checker-black]="bottomPlayer === 'BLACK'" [style.transform]="'translateY(' + (-i * 4) + 'px)'"></div>
                  }
                  <span class="rack-pile-count" [class.pile-count-white]="bottomPlayer === 'WHITE'" [class.pile-count-black]="bottomPlayer === 'BLACK'">{{ bottomOffCount }}</span>
                </div>
              }
            </div>
          </div>
        </div>

        @if (showArrows && arrows().length > 0 && svgSize().w > 0) {
          <svg
            class="analysis-arrows-svg"
            [attr.viewBox]="'0 0 ' + svgSize().w + ' ' + svgSize().h"
            [attr.width]="svgSize().w"
            [attr.height]="svgSize().h"
            aria-hidden="true"
          >
            <defs>
              <marker [attr.id]="markerId" markerWidth="9" markerHeight="9" refX="7" refY="4.5" orient="auto" markerUnits="strokeWidth">
                <path d="M 0 0.8 L 8 4.5 L 0 8.2 z" [attr.fill]="arrowColor" stroke="#0f172a" stroke-width="0.6" />
              </marker>
            </defs>
            @for (seg of arrows(); track seg.key) {
              <g>
                <line [attr.x1]="seg.x1" [attr.y1]="seg.y1" [attr.x2]="seg.x2" [attr.y2]="seg.y2" stroke="#0f172a" stroke-opacity="0.65" stroke-width="6.5" stroke-linecap="round" />
                <line [attr.x1]="seg.x1" [attr.y1]="seg.y1" [attr.x2]="seg.x2" [attr.y2]="seg.y2" [attr.stroke]="arrowColor" stroke-width="3.5" stroke-linecap="round" [attr.marker-end]="'url(#' + markerId + ')'" />
              </g>
            }
          </svg>
        }

        <div class="analysis-board-preview-overlay">
          <ng-content></ng-content>
        </div>
      </div>
    </div>
  `,
})
export class AnalysisBoardComponent implements AfterViewInit, OnChanges, OnDestroy {
  @ViewChild('stageRef') stageRef?: ElementRef<HTMLDivElement>;

  @Input({ required: true }) board!: BoardPreview;
  @Input({ required: true }) boardTheme!: BoardTheme;
  @Input() matchLength = 3;
  @Input() whiteScore = 0;
  @Input() blackScore = 0;
  @Input() whitePipCount = 167;
  @Input() blackPipCount = 167;
  @Input() cubeValue = 1;
  @Input() cubeOwner: Player | null = null;
  @Input() crawfordGame = false;
  @Input() activePlayer: Player | null = null;
  @Input() dice: number[] = [];
  @Input() showDice = false;
  @Input() arrowMoves: MoveOption[] = [];
  @Input() arrowTone: 'best' | 'mistake' | 'blunder' = 'best';
  @Input() showArrows = false;
  @Input() flipped = false;
  @Input() showScoreColumn = true;
  @Input() showPips = true;
  @Input() showPointNumbers = true;
  @Input() showCube = true;

  readonly cells = [0, 1, 2, 3, 4, 5, 6, 7, 8];
  readonly pileLayers = [0, 1, 2, 3, 4];
  readonly svgSize = signal<{ w: number; h: number }>({ w: 0, h: 0 });
  readonly arrows = signal<ArrowSegment[]>([]);

  private resizeObserver?: ResizeObserver;

  get topLeftPoints(): number[] { return this.flipped ? [11, 10, 9, 8, 7, 6] : [12, 13, 14, 15, 16, 17]; }
  get topRightPoints(): number[] { return this.flipped ? [5, 4, 3, 2, 1, 0] : [18, 19, 20, 21, 22, 23]; }
  get bottomLeftPoints(): number[] { return this.flipped ? [12, 13, 14, 15, 16, 17] : [11, 10, 9, 8, 7, 6]; }
  get bottomRightPoints(): number[] { return this.flipped ? [18, 19, 20, 21, 22, 23] : [5, 4, 3, 2, 1, 0]; }
  get topPlayer(): Player { return this.flipped ? 'WHITE' : 'BLACK'; }
  get bottomPlayer(): Player { return this.flipped ? 'BLACK' : 'WHITE'; }
  get topScore(): number { return this.topPlayer === 'WHITE' ? this.whiteScore : this.blackScore; }
  get bottomScore(): number { return this.bottomPlayer === 'WHITE' ? this.whiteScore : this.blackScore; }
  get topPips(): number { return this.topPlayer === 'WHITE' ? this.whitePipCount : this.blackPipCount; }
  get bottomPips(): number { return this.bottomPlayer === 'WHITE' ? this.whitePipCount : this.blackPipCount; }
  get topBarCount(): number { return this.topPlayer === 'WHITE' ? this.board.whiteBar : this.board.blackBar; }
  get bottomBarCount(): number { return this.bottomPlayer === 'WHITE' ? this.board.whiteBar : this.board.blackBar; }
  get topOffCount(): number { return this.topPlayer === 'WHITE' ? this.board.whiteBorneOff : this.board.blackBorneOff; }
  get bottomOffCount(): number { return this.bottomPlayer === 'WHITE' ? this.board.whiteBorneOff : this.board.blackBorneOff; }
  get cubeDisplay(): string { return this.cubeValue === 1 && this.cubeOwner === null ? '64' : String(this.cubeValue); }
  get arrowColor(): string { return ARROW_COLORS[this.arrowTone]; }
  get markerId(): string { return `ng-ma-arrow-${this.arrowTone}`; }

  formatPointNumber(pointIndex: number): number {
    const viewPlayer = this.activePlayer ?? (this.flipped ? 'BLACK' : 'WHITE');
    return viewPlayer === 'WHITE' ? pointIndex + 1 : 24 - pointIndex;
  }

  hasPip(val: number, cell: number): boolean {
    return (PIP_LAYOUTS[val] ?? PIP_LAYOUTS[1]).includes(cell);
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

  ngAfterViewInit(): void {
    this.scheduleArrowCompute();
    const el = this.stageRef?.nativeElement;
    if (el && typeof ResizeObserver !== 'undefined') {
      this.resizeObserver = new ResizeObserver(() => this.computeArrows());
      this.resizeObserver.observe(el);
    }
  }

  ngOnChanges(): void {
    this.scheduleArrowCompute();
  }

  ngOnDestroy(): void {
    this.resizeObserver?.disconnect();
  }

  private scheduleArrowCompute(): void {
    window.requestAnimationFrame(() => this.computeArrows());
  }

  private computeArrows(): void {
    const stage = this.stageRef?.nativeElement;
    if (!stage) return;
    const rect = stage.getBoundingClientRect();
    this.svgSize.set({ w: rect.width, h: rect.height });

    if (!this.showArrows || !this.arrowMoves?.length || !this.activePlayer) {
      this.arrows.set([]);
      return;
    }

    const getAnchor = (pt: number): { x: number; y: number } | null => {
      if (pt === BAR_POINT) {
        const el = stage.querySelector(`[data-bar-side="${this.activePlayer}"]`) as HTMLElement | null;
        if (!el) return null;
        const r = el.getBoundingClientRect();
        return { x: r.left - rect.left + r.width / 2, y: r.top - rect.top + r.height / 2 };
      }
      if (pt === BEAR_OFF_POINT) {
        const el = stage.querySelector(`[data-bearoff-side="${this.activePlayer}"]`) as HTMLElement | null;
        if (!el) return null;
        const r = el.getBoundingClientRect();
        return { x: r.left - rect.left + r.width / 2, y: r.top - rect.top + r.height / 2 };
      }
      const el = stage.querySelector(`[data-point-idx="${pt}"]`) as HTMLElement | null;
      if (!el) return null;
      const r = el.getBoundingClientRect();
      const isTop = el.dataset['isTop'] === 'true';
      const count = Math.abs(this.board.points[pt] ?? 0);
      const stack = Math.min(Math.max(1, count), 4);
      const offset = Math.min(r.height * 0.72, 18 + (stack - 1) * 20);
      return { x: r.left - rect.left + r.width / 2, y: isTop ? r.top - rect.top + offset : r.bottom - rect.top - offset };
    };

    const merged = mergeChainedMoves(this.arrowMoves, this.board, this.activePlayer);
    const counts = new Map<string, number>();
    const seen = new Map<string, number>();
    for (const s of merged) {
      const k = `${s.fromPoint}->${s.toPoint}`;
      counts.set(k, (counts.get(k) ?? 0) + 1);
    }

    const next: ArrowSegment[] = [];
    for (let i = 0; i < merged.length; i++) {
      const seg = merged[i];
      const start = getAnchor(seg.fromPoint);
      const end = getAnchor(seg.toPoint);
      if (!start || !end) continue;
      const k = `${seg.fromPoint}->${seg.toPoint}`;
      const total = counts.get(k) ?? 1;
      const idx = seen.get(k) ?? 0;
      seen.set(k, idx + 1);

      const dx = end.x - start.x;
      const dy = end.y - start.y;
      const len = Math.hypot(dx, dy) || 1;
      const trimEnd = Math.min(10, len * 0.15);
      const nx = -dy / len;
      const ny = dx / len;
      const pOffset = total > 1 ? (idx - (total - 1) / 2) * 11 : 0;
      next.push({
        key: `${k}-${i}`,
        x1: start.x + nx * pOffset,
        y1: start.y + ny * pOffset,
        x2: end.x - (dx / len) * trimEnd + nx * pOffset,
        y2: end.y - (dy / len) * trimEnd + ny * pOffset,
      });
    }
    this.arrows.set(next);
  }
}
