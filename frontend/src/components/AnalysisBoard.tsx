import React, { useCallback, useLayoutEffect, useRef, useState } from 'react';
import {
  BAR_POINT,
  BEAR_OFF_POINT,
  BoardPreview,
  BoardTheme,
  MoveOption,
  Player,
} from '../types/game';

interface AnalysisBoardProps {
  board: BoardPreview;
  boardTheme: BoardTheme;
  matchLength: number;
  whiteScore: number;
  blackScore: number;
  whitePipCount: number;
  blackPipCount: number;
  cubeValue: number;
  cubeOwner: Player | null;
  crawfordGame: boolean;
  activePlayer: Player | null;
  dice: number[];
  showDice: boolean;
  arrowMoves: MoveOption[];
  arrowTone: 'best' | 'mistake' | 'blunder';
  showArrows: boolean;
  flipped?: boolean;
  previewOverlay?: React.ReactNode;
  showScoreColumn?: boolean;
  showPips?: boolean;
  showPointNumbers?: boolean;
  showCube?: boolean;
}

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

const MAX_VISIBLE_CHECKERS = 5;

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

  // Track which intermediate points have already been hit so subsequent legs can chain
  const clearedBlots = new Set<number>();
  const chains: Array<{ fromPoint: number; toPoint: number }> = [];

  for (const leg of raw) {
    // Try chaining onto an existing segment ending at leg.fromPoint if it did not hit a blot
    const idx = chains.findIndex(
      (seg) =>
        seg.toPoint === leg.fromPoint &&
        seg.toPoint >= 0 &&
        seg.toPoint <= 23 &&
        (!isOpponentBlot(seg.toPoint) || clearedBlots.has(seg.toPoint)),
    );
    if (idx >= 0) {
      chains[idx] = { fromPoint: chains[idx].fromPoint, toPoint: leg.toPoint };
    } else {
      chains.push({ fromPoint: leg.fromPoint, toPoint: leg.toPoint });
    }
    if (isOpponentBlot(leg.toPoint)) {
      clearedBlots.add(leg.toPoint);
    }
  }
  return chains;
}

export const AnalysisBoard: React.FC<AnalysisBoardProps> = ({
  board,
  boardTheme,
  matchLength,
  whiteScore,
  blackScore,
  whitePipCount,
  blackPipCount,
  cubeValue,
  cubeOwner,
  crawfordGame,
  activePlayer,
  dice,
  showDice,
  arrowMoves,
  arrowTone,
  showArrows,
  flipped = false,
  previewOverlay = null,
  showScoreColumn = true,
  showPips = true,
  showPointNumbers = true,
  showCube = true,
}) => {
  const stageRef = useRef<HTMLDivElement | null>(null);
  const [svgSize, setSvgSize] = useState<{ w: number; h: number }>({ w: 0, h: 0 });
  const [arrows, setArrows] = useState<ArrowSegment[]>([]);

  // Normal orientation (flipped=false): WHITE moves 23->0 (home bottom-right), BLACK at top
  // Flipped orientation (flipped=true): BLACK moves 0->23 (home bottom-right), WHITE at top
  const topLeftPoints = flipped ? [11, 10, 9, 8, 7, 6] : [12, 13, 14, 15, 16, 17];
  const topRightPoints = flipped ? [5, 4, 3, 2, 1, 0] : [18, 19, 20, 21, 22, 23];
  const bottomLeftPoints = flipped ? [12, 13, 14, 15, 16, 17] : [11, 10, 9, 8, 7, 6];
  const bottomRightPoints = flipped ? [18, 19, 20, 21, 22, 23] : [5, 4, 3, 2, 1, 0];

  const topPlayer: Player = flipped ? 'WHITE' : 'BLACK';
  const bottomPlayer: Player = flipped ? 'BLACK' : 'WHITE';

  const topScore = topPlayer === 'WHITE' ? whiteScore : blackScore;
  const bottomScore = bottomPlayer === 'WHITE' ? whiteScore : blackScore;
  const topPips = topPlayer === 'WHITE' ? whitePipCount : blackPipCount;
  const bottomPips = bottomPlayer === 'WHITE' ? whitePipCount : blackPipCount;
  const topBarCount = topPlayer === 'WHITE' ? board.whiteBar : board.blackBar;
  const bottomBarCount = bottomPlayer === 'WHITE' ? board.whiteBar : board.blackBar;
  const topOffCount = topPlayer === 'WHITE' ? board.whiteBorneOff : board.blackBorneOff;
  const bottomOffCount = bottomPlayer === 'WHITE' ? board.whiteBorneOff : board.blackBorneOff;

  const formatPointNumber = (pointIndex: number): number => {
    const viewPlayer = activePlayer ?? (flipped ? 'BLACK' : 'WHITE');
    return viewPlayer === 'WHITE' ? pointIndex + 1 : 24 - pointIndex;
  };

  const computeArrows = useCallback(() => {
    const stage = stageRef.current;
    if (!stage) return;
    const rect = stage.getBoundingClientRect();
    setSvgSize({ w: rect.width, h: rect.height });

    if (!showArrows || !arrowMoves || arrowMoves.length === 0 || !activePlayer) {
      setArrows([]);
      return;
    }

    const getAnchor = (pt: number, isDestination: boolean): { x: number; y: number } | null => {
      if (pt === BAR_POINT) {
        const el = stage.querySelector(`[data-bar-side="${activePlayer}"]`) as HTMLElement | null;
        if (!el) return null;
        const r = el.getBoundingClientRect();
        return { x: r.left - rect.left + r.width / 2, y: r.top - rect.top + r.height / 2 };
      }
      if (pt === BEAR_OFF_POINT) {
        const el = stage.querySelector(`[data-bearoff-side="${activePlayer}"]`) as HTMLElement | null;
        if (!el) return null;
        const r = el.getBoundingClientRect();
        return { x: r.left - rect.left + r.width / 2, y: r.top - rect.top + r.height / 2 };
      }
      const el = stage.querySelector(`[data-point-idx="${pt}"]`) as HTMLElement | null;
      if (!el) return null;
      const r = el.getBoundingClientRect();
      const isTop = el.dataset.isTop === 'true';
      const count = Math.abs(board.points[pt] ?? 0);
      const effectiveStack = Math.min(isDestination ? Math.max(1, count) : Math.max(1, count), 4);
      const checkerOffset = Math.min(r.height * 0.72, 18 + (effectiveStack - 1) * 20);
      const y = isTop ? r.top - rect.top + checkerOffset : r.bottom - rect.top - checkerOffset;
      return { x: r.left - rect.left + r.width / 2, y };
    };

    const merged = mergeChainedMoves(arrowMoves, board, activePlayer);

    // Group identical from->to pairs to offset parallel arrows slightly
    const counts = new Map<string, number>();
    const seen = new Map<string, number>();
    for (const seg of merged) {
      const k = `${seg.fromPoint}->${seg.toPoint}`;
      counts.set(k, (counts.get(k) ?? 0) + 1);
    }

    const result: ArrowSegment[] = [];
    for (let i = 0; i < merged.length; i++) {
      const seg = merged[i];
      const start = getAnchor(seg.fromPoint, false);
      const end = getAnchor(seg.toPoint, true);
      if (!start || !end) continue;

      const pairKey = `${seg.fromPoint}->${seg.toPoint}`;
      const total = counts.get(pairKey) ?? 1;
      const idx = seen.get(pairKey) ?? 0;
      seen.set(pairKey, idx + 1);

      const dx = end.x - start.x;
      const dy = end.y - start.y;
      const len = Math.hypot(dx, dy) || 1;
      // Shorten the end slightly so the arrowhead lands cleanly on the checker/point
      const trimEnd = Math.min(10, len * 0.15);
      const nx = -dy / len;
      const ny = dx / len;
      const parallelOffset = total > 1 ? (idx - (total - 1) / 2) * 11 : 0;

      result.push({
        key: `${pairKey}-${i}`,
        x1: start.x + nx * parallelOffset,
        y1: start.y + ny * parallelOffset,
        x2: end.x - (dx / len) * trimEnd + nx * parallelOffset,
        y2: end.y - (dy / len) * trimEnd + ny * parallelOffset,
      });
    }
    setArrows(result);
  }, [arrowMoves, activePlayer, board, flipped, showArrows]);

  useLayoutEffect(() => {
    computeArrows();
    const stage = stageRef.current;
    if (!stage || typeof ResizeObserver === 'undefined') return;
    const ro = new ResizeObserver(() => computeArrows());
    ro.observe(stage);
    return () => ro.disconnect();
  }, [computeArrows]);

  const renderCheckers = (count: number, isWhite: boolean) => {
    const absCount = Math.abs(count);
    const visible = Math.min(absCount, MAX_VISIBLE_CHECKERS);
    return Array.from({ length: visible }, (_, idx) => {
      const showBadge = idx === visible - 1 && absCount > MAX_VISIBLE_CHECKERS;
      return (
        <div
          key={idx}
          className={`checker ${isWhite ? 'checker-white' : 'checker-black'}`}
        >
          {showBadge ? <span className="checker-badge">{absCount}</span> : null}
        </div>
      );
    });
  };

  const renderRackCheckers = (count: number, isWhite: boolean) => {
    if (count === 0) return <div className="rack-empty" />;
    const visible = Math.min(count, 8);
    if (count <= 8) {
      return (
        <div className="rack-stack">
          {Array.from({ length: visible }, (_, idx) => (
            <div
              key={idx}
              className={`rack-checker ${isWhite ? 'rack-checker-white' : 'rack-checker-black'}`}
            />
          ))}
        </div>
      );
    }
    return (
      <div className="rack-pile" aria-label={`${count} borne off checkers`}>
        {Array.from({ length: 5 }, (_, idx) => (
          <div
            key={idx}
            className={`rack-pile-layer ${isWhite ? 'rack-checker-white' : 'rack-checker-black'}`}
            style={{ transform: `translateY(${-idx * 4}px)` }}
          />
        ))}
        <span className={`rack-pile-count ${isWhite ? 'pile-count-white' : 'pile-count-black'}`}>
          {count}
        </span>
      </div>
    );
  };

  const renderPoint = (pointIndex: number, isTop: boolean) => {
    const value = board.points[pointIndex] ?? 0;
    const isDarkTriangle = pointIndex % 2 === 0;
    return (
      <div
        key={pointIndex}
        data-point-idx={pointIndex}
        data-is-top={isTop ? 'true' : 'false'}
        className={`point analysis-point ${isTop ? 'point-top' : 'point-bottom'} ${isDarkTriangle ? 'point-dark' : 'point-light'}`}
      >
        {showPointNumbers ? (
          <span className="point-number analysis-point-number">
            {formatPointNumber(pointIndex)}
          </span>
        ) : null}
        <div className={`checker-stack ${isTop ? 'stack-top' : 'stack-bottom'}`}>
          {value !== 0 ? renderCheckers(value, value > 0) : null}
        </div>
      </div>
    );
  };

  const renderStaticDice = (player: Player) => {
    if (!showDice || dice.length === 0) return null;
    const ownerClass = player === 'BLACK' ? 'die-black' : 'die-white';
    return (
      <div className="board-dice-overlay analysis-dice-overlay" aria-label={`${player} rolled ${dice.join('-')}`}>
        {dice.slice(0, 2).map((val, idx) => {
          const pips = PIP_LAYOUTS[val] ?? PIP_LAYOUTS[1];
          return (
            <div key={idx} className={`graphical-die ${ownerClass}`}>
              <div className="pip-grid">
                {Array.from({ length: 9 }, (_, cell) => (
                  <span key={cell} className={pips.includes(cell) ? 'pip pip-visible' : 'pip'} />
                ))}
              </div>
            </div>
          );
        })}
      </div>
    );
  };

  const cubeDisplay = cubeValue === 1 && cubeOwner === null ? '64' : String(cubeValue);
  const renderCube = (posClass: string) => (
    <div
      className={`analysis-cube ${posClass} ${cubeOwner === null ? 'analysis-cube-centered' : ''}`}
      title={
        crawfordGame
          ? 'Crawford game — cube unavailable'
          : cubeOwner === null
            ? 'Doubling cube centered'
            : `${cubeOwner} owns ${cubeValue} cube`
      }
    >
      <span>{cubeDisplay}</span>
      {crawfordGame ? <span className="analysis-cube-cr">CR</span> : null}
    </div>
  );

  const arrowColor = ARROW_COLORS[arrowTone];
  const markerId = `ma-arrow-head-${arrowTone}`;

  const themeStyle = {
    '--board-frame': boardTheme.frame,
    '--board-bar': boardTheme.bar,
    '--board-bar-selected': boardTheme.barSelected,
    '--board-tray-border': boardTheme.trayBorder,
    '--board-felt': boardTheme.felt,
    '--point-dark': boardTheme.pointDark,
    '--point-light': boardTheme.pointLight,
  } as React.CSSProperties;

  return (
    <div className="analysis-board-shell" style={themeStyle}>
      {showScoreColumn ? (
        <div className="analysis-score-col">
          <div className={`analysis-score-card ${topPlayer === 'WHITE' ? 'score-white' : 'score-black'}`}>
            <div className="analysis-score-num">{topScore}</div>
            <div className="analysis-score-meta">TO <strong>{matchLength}</strong></div>
          </div>
          <div className={`analysis-score-card ${bottomPlayer === 'WHITE' ? 'score-white' : 'score-black'}`}>
            <div className="analysis-score-meta">TO <strong>{matchLength}</strong></div>
            <div className="analysis-score-num">{bottomScore}</div>
          </div>
        </div>
      ) : null}

      <div className="analysis-board-stage" ref={stageRef}>
        <div className="board analysis-board">
          {/* Left Half */}
          <div className="board-half">
            <div className="point-row">
              {topLeftPoints.map((p) => renderPoint(p, true))}
            </div>
            {showDice && activePlayer === 'BLACK' && !flipped ? renderStaticDice('BLACK') : null}
            {showDice && activePlayer === 'WHITE' && flipped ? renderStaticDice('WHITE') : null}
            <div className="point-row">
              {bottomLeftPoints.map((p) => renderPoint(p, false))}
            </div>
          </div>

          {/* Center Bar */}
          <div className="bar analysis-bar">
            <div className="bar-cube-slot bar-cube-top">
              {showCube && cubeOwner === topPlayer ? renderCube('analysis-cube-owned') : null}
            </div>

            <div className="bar-section analysis-bar-section" data-bar-side={topPlayer}>
              {showPips ? <span className="analysis-pip">{topPips}</span> : null}
              {topBarCount > 0 ? renderCheckers(topBarCount, topPlayer === 'WHITE') : null}
            </div>

            <div className="bar-middle">
              {showCube && cubeOwner === null ? renderCube('analysis-cube-mid') : null}
            </div>

            <div className="bar-section analysis-bar-section" data-bar-side={bottomPlayer}>
              {bottomBarCount > 0 ? renderCheckers(bottomBarCount, bottomPlayer === 'WHITE') : null}
              {showPips ? <span className="analysis-pip">{bottomPips}</span> : null}
            </div>

            <div className="bar-cube-slot bar-cube-bottom">
              {showCube && cubeOwner === bottomPlayer ? renderCube('analysis-cube-owned') : null}
            </div>
          </div>

          {/* Right Half */}
          <div className="board-half">
            <div className="point-row">
              {topRightPoints.map((p) => renderPoint(p, true))}
            </div>
            {showDice && activePlayer === 'WHITE' && !flipped ? renderStaticDice('WHITE') : null}
            {showDice && activePlayer === 'BLACK' && flipped ? renderStaticDice('BLACK') : null}
            <div className="point-row">
              {bottomRightPoints.map((p) => renderPoint(p, false))}
            </div>
          </div>
        </div>

        {/* Bear-Off Tray */}
        <div className="bear-off-tray analysis-bear-off">
          <div className="rack-section" data-bearoff-side={topPlayer}>
            <div className="rack-slot">{renderRackCheckers(topOffCount, topPlayer === 'WHITE')}</div>
          </div>
          <div className="rack-divider" />
          <div className="rack-section" data-bearoff-side={bottomPlayer}>
            <div className="rack-slot">{renderRackCheckers(bottomOffCount, bottomPlayer === 'WHITE')}</div>
          </div>
        </div>

        {/* SVG Arrow Overlay */}
        {showArrows && arrows.length > 0 && svgSize.w > 0 ? (
          <svg
            className="analysis-arrows-svg"
            viewBox={`0 0 ${svgSize.w} ${svgSize.h}`}
            width={svgSize.w}
            height={svgSize.h}
            aria-hidden="true"
          >
            <defs>
              <marker
                id={markerId}
                markerWidth="9"
                markerHeight="9"
                refX="7"
                refY="4.5"
                orient="auto"
                markerUnits="strokeWidth"
              >
                <path d="M 0 0.8 L 8 4.5 L 0 8.2 z" fill={arrowColor} stroke="#0f172a" strokeWidth="0.6" />
              </marker>
            </defs>
            {arrows.map((seg) => (
              <g key={seg.key}>
                <line
                  x1={seg.x1}
                  y1={seg.y1}
                  x2={seg.x2}
                  y2={seg.y2}
                  stroke="#0f172a"
                  strokeOpacity="0.65"
                  strokeWidth="6.5"
                  strokeLinecap="round"
                />
                <line
                  x1={seg.x1}
                  y1={seg.y1}
                  x2={seg.x2}
                  y2={seg.y2}
                  stroke={arrowColor}
                  strokeWidth="3.5"
                  strokeLinecap="round"
                  markerEnd={`url(#${markerId})`}
                />
              </g>
            ))}
          </svg>
        ) : null}

        {previewOverlay ? (
          <div className="analysis-board-preview-overlay">{previewOverlay}</div>
        ) : null}
      </div>
    </div>
  );
};
