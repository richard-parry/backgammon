import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  exportHistoricalMatchMat,
  getFullMatchAnalysis,
  listMatchHistoryPage,
  toggleMatchStar,
} from '../api/gameApi';
import {
  BOARD_THEMES,
  BoardPreview,
  BoardTheme,
  BoardThemeId,
  FullMatchAnalysisResponse,
  MatchSummaryDto,
} from '../types/game';
import { AnalysisBoard } from './AnalysisBoard';
import { MatchAnalysisView } from './MatchAnalysisView';

interface MatchHistoryPageProps {
  boardTheme: BoardTheme;
  onChangeBoardTheme: (themeId: BoardThemeId) => void;
  authUsername: string;
}

const PAGE_SIZE = 20;

const STARTING_BOARD: BoardPreview = {
  points: [
    -2, 0, 0, 0, 0, 5,
    0, 3, 0, 0, 0, -5,
    5, 0, 0, 0, -3, 0,
    -5, 0, 0, 0, 0, 2,
  ],
  whiteBar: 0,
  blackBar: 0,
  whiteBorneOff: 0,
  blackBorneOff: 0,
};

function formatPr(pr: number | null | undefined): string {
  if (pr === null || pr === undefined || Number.isNaN(pr)) return '—';
  return pr < 10 ? pr.toFixed(1) : String(Math.round(pr));
}

function prToneClass(pr: number | null | undefined): string {
  if (pr === null || pr === undefined || Number.isNaN(pr)) return 'pr-none';
  if (pr < 8) return 'pr-elite';
  if (pr < 14) return 'pr-strong';
  if (pr < 22) return 'pr-mid';
  return 'pr-high';
}

function triggerMatDownload(filename: string, content: string) {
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

export const MatchHistoryPage: React.FC<MatchHistoryPageProps> = ({
  boardTheme,
  onChangeBoardTheme,
}) => {
  const [matches, setMatches] = useState<MatchSummaryDto[]>([]);
  const [availableLengths, setAvailableLengths] = useState<number[]>([]);
  const [totalElements, setTotalElements] = useState<number>(0);
  const [hasMore, setHasMore] = useState<boolean>(false);
  const [loadingInitial, setLoadingInitial] = useState<boolean>(true);
  const [loadingMore, setLoadingMore] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);

  const [starredOnly, setStarredOnly] = useState<boolean>(false);
  const [lengthFilter, setLengthFilter] = useState<string>('ALL');
  const [typeFilter, setTypeFilter] = useState<string>('ALL');

  const [themePickerOpen, setThemePickerOpen] = useState<boolean>(false);
  const [activeAnalysis, setActiveAnalysis] = useState<FullMatchAnalysisResponse | null>(null);
  const [analysisLoadingId, setAnalysisLoadingId] = useState<string | null>(null);
  const [analysisError, setAnalysisError] = useState<string | null>(null);

  const listRef = useRef<HTMLDivElement | null>(null);
  const sentinelRef = useRef<HTMLDivElement | null>(null);
  const pageRef = useRef<number>(0);
  const requestNonceRef = useRef<number>(0);
  const loadingMoreRef = useRef<boolean>(false);

  const fetchPage = useCallback(
    async (targetPage: number, replace: boolean) => {
      const nonce = replace ? ++requestNonceRef.current : requestNonceRef.current;
      if (replace) {
        setLoadingInitial(true);
        setLoadingMore(false);
        loadingMoreRef.current = false;
        setError(null);
      } else {
        if (loadingMoreRef.current) return;
        loadingMoreRef.current = true;
        setLoadingMore(true);
      }

      try {
        const result = await listMatchHistoryPage({
          page: targetPage,
          size: PAGE_SIZE,
          hasMoves: true,
          starred: starredOnly ? true : undefined,
          matchLength: lengthFilter !== 'ALL' ? Number(lengthFilter) : undefined,
          source: typeFilter !== 'ALL' ? typeFilter : undefined,
        });

        if (requestNonceRef.current !== nonce) {
          return;
        }

        pageRef.current = result.page;
        setTotalElements(result.totalElements);
        setHasMore(result.hasMore);
        setAvailableLengths(result.availableMatchLengths);

        if (replace) {
          setMatches(result.items);
          if (listRef.current) {
            listRef.current.scrollTop = 0;
          }
        } else {
          setMatches((prev) => {
            const seen = new Set(prev.map((m) => m.id));
            const next = [...prev];
            for (const item of result.items) {
              if (!seen.has(item.id)) {
                seen.add(item.id);
                next.push(item);
              }
            }
            return next;
          });
        }
      } catch (err) {
        if (requestNonceRef.current !== nonce) {
          return;
        }
        setError(err instanceof Error ? err.message : 'Failed to load match history');
      } finally {
        if (requestNonceRef.current === nonce) {
          if (replace) {
            setLoadingInitial(false);
          } else {
            loadingMoreRef.current = false;
            setLoadingMore(false);
          }
        }
      }
    },
    [starredOnly, lengthFilter, typeFilter],
  );

  useEffect(() => {
    pageRef.current = 0;
    void fetchPage(0, true);
  }, [fetchPage]);

  const loadNextPage = useCallback(() => {
    if (loadingInitial || loadingMoreRef.current || !hasMore) {
      return;
    }
    void fetchPage(pageRef.current + 1, false);
  }, [fetchPage, hasMore, loadingInitial]);

  // Observe sentinel element near bottom of match list to trigger next page fetch
  useEffect(() => {
    const root = listRef.current;
    const sentinel = sentinelRef.current;
    if (!root || !sentinel || !hasMore || loadingInitial || activeAnalysis) {
      return;
    }
    if (typeof IntersectionObserver === 'undefined') {
      return;
    }

    const observer = new IntersectionObserver(
      (entries) => {
        if (entries.some((entry) => entry.isIntersecting)) {
          loadNextPage();
        }
      },
      { root, rootMargin: '160px' },
    );
    observer.observe(sentinel);
    return () => observer.disconnect();
  }, [hasMore, loadingInitial, loadNextPage, matches.length, activeAnalysis]);

  const handleListScroll = useCallback(
    (e: React.UIEvent<HTMLDivElement>) => {
      if (!hasMore || loadingInitial || loadingMoreRef.current) {
        return;
      }
      const el = e.currentTarget;
      if (el.scrollHeight - el.scrollTop - el.clientHeight < 180) {
        loadNextPage();
      }
    },
    [hasMore, loadingInitial, loadNextPage],
  );

  const handleOpenMatch = async (match: MatchSummaryDto) => {
    setAnalysisLoadingId(match.id);
    setAnalysisError(null);
    try {
      const result = await getFullMatchAnalysis(match.id, 0);
      setActiveAnalysis(result);
      setMatches((prev) =>
        prev.map((m) =>
          m.id === match.id
            ? { ...m, whitePr: result.whiteStats.pr, blackPr: result.blackStats.pr }
            : m,
        ),
      );
    } catch (err) {
      setAnalysisError(err instanceof Error ? err.message : 'Failed to analyze match');
    } finally {
      setAnalysisLoadingId(null);
    }
  };

  const handleToggleStar = async (matchId: string) => {
    try {
      const updated = await toggleMatchStar(matchId);
      setMatches((prev) => {
        if (starredOnly && !updated.starred) {
          return prev.filter((m) => m.id !== matchId);
        }
        return prev.map((m) => (m.id === matchId ? { ...m, starred: updated.starred } : m));
      });
      if (starredOnly && !updated.starred) {
        setTotalElements((prev) => Math.max(0, prev - 1));
      }
      setActiveAnalysis((prev) =>
        prev && prev.matchId === matchId ? { ...prev, starred: updated.starred } : prev,
      );
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to update star status');
    }
  };

  const handleDownloadMat = async (matchId: string, e?: React.MouseEvent) => {
    if (e) e.stopPropagation();
    try {
      const { filename, content } = await exportHistoricalMatchMat(matchId);
      triggerMatDownload(filename, content);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to download .mat file');
    }
  };

  if (activeAnalysis) {
    return (
      <MatchAnalysisView
        analysis={activeAnalysis}
        boardTheme={boardTheme}
        onClose={() => setActiveAnalysis(null)}
        onToggleStar={() => void handleToggleStar(activeAnalysis.matchId)}
        onDownloadMat={() => void handleDownloadMat(activeAnalysis.matchId)}
      />
    );
  }

  const hasActiveFilter = starredOnly || lengthFilter !== 'ALL' || typeFilter !== 'ALL';

  return (
    <div className="match-history-page">
      <div className="mh-sidebar">
        <div className="mh-filters">
          <button
            type="button"
            className={`mh-star-filter ${starredOnly ? 'active' : ''}`}
            onClick={() => setStarredOnly((v) => !v)}
            title={starredOnly ? 'Showing starred matches only' : 'Filter starred matches'}
            aria-pressed={starredOnly}
          >
            {starredOnly ? '★' : '☆'}
          </button>

          <select
            className="mh-select"
            value={lengthFilter}
            onChange={(e) => setLengthFilter(e.target.value)}
            aria-label="Filter by match length"
          >
            <option value="ALL">Length</option>
            {availableLengths.map((len) => (
              <option key={len} value={String(len)}>
                {len} pt
              </option>
            ))}
          </select>

          <select
            className="mh-select"
            value={typeFilter}
            onChange={(e) => setTypeFilter(e.target.value)}
            aria-label="Filter by match source"
          >
            <option value="ALL">Source</option>
            <option value="IMPORTED">Imported</option>
            <option value="ONE_PLAYER">vs CPU</option>
            <option value="TWO_PLAYER">Local 2P</option>
          </select>
        </div>

        {error ? (
          <div className="mh-error" role="alert">
            <span>{error}</span>
            <button
              type="button"
              className="btn error-action-btn"
              onClick={() => void fetchPage(0, true)}
            >
              Retry
            </button>
          </div>
        ) : null}

        {analysisError ? (
          <div className="mh-error" role="alert">
            <span>{analysisError}</span>
            <button type="button" className="btn error-action-btn" onClick={() => setAnalysisError(null)}>
              Dismiss
            </button>
          </div>
        ) : null}

        <div className="mh-list" ref={listRef} onScroll={handleListScroll}>
          {loadingInitial ? (
            <div className="mh-empty">Loading matches…</div>
          ) : matches.length === 0 ? (
            <div className="mh-empty">
              {!hasActiveFilter && totalElements === 0
                ? 'No saved matches with moves yet. Play a match or import a Jellyfish .mat file to analyze it here.'
                : 'No matches match the current filters.'}
            </div>
          ) : (
            <>
              {matches.map((m) => {
                const userIsBlack = m.userPerspective === 'BLACK';
                const topName = userIsBlack ? m.player2Name : m.player1Name;
                const botName = userIsBlack ? m.player1Name : m.player2Name;
                const topScore = userIsBlack ? m.blackScore : m.whiteScore;
                const botScore = userIsBlack ? m.whiteScore : m.blackScore;
                const topPr = userIsBlack ? m.blackPr : m.whitePr;
                const botPr = userIsBlack ? m.whitePr : m.blackPr;
                const topWon = m.winner !== null && (userIsBlack ? m.winner === 'BLACK' : m.winner === 'WHITE');
                const botWon = m.winner !== null && (userIsBlack ? m.winner === 'WHITE' : m.winner === 'BLACK');
                const isAnalyzing = analysisLoadingId === m.id;
                const playedDate = m.startedAt ? m.startedAt.slice(0, 10) : '';

                return (
                  <div
                    key={m.id}
                    role="button"
                    tabIndex={0}
                    className={`mh-match-card ${isAnalyzing ? 'loading' : ''}`}
                    onClick={() => void handleOpenMatch(m)}
                    onKeyDown={(e) => {
                      if (e.key === 'Enter' || e.key === ' ') {
                        e.preventDefault();
                        void handleOpenMatch(m);
                      }
                    }}
                    title={`${m.matchLength} pt match · ${playedDate}${m.sourceSite ? ` · ${m.sourceSite}` : ''}`}
                  >
                    <div className="mh-card-rows">
                      <div className="mh-card-row">
                        <span className={`mh-score-box ${topWon ? 'winner' : ''}`}>{topScore}</span>
                        <span className={`mh-pr-badge ${prToneClass(topPr)}`}>
                          <span className="mh-pr-gem">◆</span>
                          {formatPr(topPr)}
                        </span>
                        <span className="mh-player-name">{topName}</span>
                      </div>
                      <div className="mh-card-row">
                        <span className={`mh-score-box ${botWon ? 'winner' : ''}`}>{botScore}</span>
                        <span className={`mh-pr-badge ${prToneClass(botPr)}`}>
                          <span className="mh-pr-gem">◆</span>
                          {formatPr(botPr)}
                        </span>
                        <span className="mh-player-name">{botName}</span>
                      </div>
                    </div>

                    <div className="mh-card-actions">
                      {isAnalyzing ? (
                        <span className="analysis-spinner mh-card-spinner" aria-label="Analyzing match" />
                      ) : (
                        <>
                          <button
                            type="button"
                            className={`mh-icon-action ${m.starred ? 'starred' : ''}`}
                            onClick={(e) => {
                              e.stopPropagation();
                              void handleToggleStar(m.id);
                            }}
                            title={m.starred ? 'Unstar match' : 'Star match'}
                            aria-label={m.starred ? 'Unstar match' : 'Star match'}
                          >
                            {m.starred ? '★' : '☆'}
                          </button>
                          <button
                            type="button"
                            className="mh-icon-action"
                            onClick={(e) => void handleDownloadMat(m.id, e)}
                            title="Download Jellyfish .mat"
                            aria-label="Download Jellyfish .mat"
                          >
                            ↓
                          </button>
                        </>
                      )}
                    </div>
                  </div>
                );
              })}

              {loadingMore ? (
                <div className="mh-loading-more">
                  <span className="analysis-spinner mh-card-spinner" aria-hidden="true" />
                  <span>Loading more matches…</span>
                </div>
              ) : null}

              <div ref={sentinelRef} className="mh-scroll-sentinel" aria-hidden="true" />
            </>
          )}
        </div>
      </div>

      <div className="mh-preview-pane">
        <AnalysisBoard
          board={STARTING_BOARD}
          boardTheme={boardTheme}
          matchLength={3}
          whiteScore={0}
          blackScore={0}
          whitePipCount={167}
          blackPipCount={167}
          cubeValue={1}
          cubeOwner={null}
          crawfordGame={false}
          activePlayer={null}
          dice={[]}
          showDice={false}
          arrowMoves={[]}
          arrowTone="best"
          showArrows={false}
          showScoreColumn={false}
          showPips={false}
          showPointNumbers={false}
          showCube={false}
          previewOverlay={
            <div className="mh-change-board-wrap">
              <button
                type="button"
                className="mh-change-board-btn"
                onClick={() => setThemePickerOpen((v) => !v)}
              >
                ↻ Change Board
              </button>
              {themePickerOpen ? (
                <div className="mh-theme-popover" role="menu">
                  {BOARD_THEMES.map((t) => (
                    <button
                      key={t.id}
                      type="button"
                      className={`mh-theme-option ${t.id === boardTheme.id ? 'active' : ''}`}
                      onClick={() => {
                        onChangeBoardTheme(t.id);
                        setThemePickerOpen(false);
                      }}
                    >
                      <span
                        className="mh-theme-dot"
                        style={{ backgroundColor: t.felt, borderColor: t.frame }}
                      />
                      <span>{t.name}</span>
                    </button>
                  ))}
                </div>
              ) : null}
            </div>
          }
        />
      </div>
    </div>
  );
};
