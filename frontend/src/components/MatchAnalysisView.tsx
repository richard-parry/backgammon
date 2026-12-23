import React, { useEffect, useMemo, useRef, useState } from 'react';
import { getMatchTurnDetail } from '../api/gameApi';
import {
  AnalyzedMoveEntry,
  BoardTheme,
  CandidateMoveDto,
  FullMatchAnalysisResponse,
  MoveOption,
  Player,
} from '../types/game';
import { AnalysisBoard } from './AnalysisBoard';

interface MatchAnalysisViewProps {
  analysis: FullMatchAnalysisResponse;
  boardTheme: BoardTheme;
  onClose: () => void;
  onToggleStar: () => void;
  onDownloadMat: () => void;
}

const MINI_PIP_LAYOUTS: Record<number, number[]> = {
  1: [4],
  2: [0, 8],
  3: [0, 4, 8],
  4: [0, 2, 6, 8],
  5: [0, 2, 4, 6, 8],
  6: [0, 2, 3, 5, 6, 8],
};

function formatEq(value: number): string {
  const rounded = Math.abs(value) < 0.0005 ? 0 : value;
  return `${rounded >= 0 ? '+' : ''}${rounded.toFixed(3)}`;
}

function formatDiff(value: number): string {
  const rounded = Math.abs(value) < 0.0005 ? 0 : value;
  return `(${rounded >= 0 ? (rounded === 0 ? '-0.000' : `+${rounded.toFixed(3)}`) : rounded.toFixed(3)})`;
}

function formatPct(prob: number): string {
  return `${(prob * 100).toFixed(1)}%`;
}

function severityDotClass(entry: { isBlunder: boolean; isMistake: boolean }): string | null {
  if (entry.isBlunder) return 'ma-dot-blunder';
  if (entry.isMistake) return 'ma-dot-mistake';
  return null;
}

function candidateSeverityClass(cand: CandidateMoveDto, isTop: boolean): string {
  if (isTop || cand.equityDiff > -0.04) return 'ma-dot-best';
  if (cand.equityDiff <= -0.08) return 'ma-dot-blunder';
  return 'ma-dot-mistake';
}

const MiniDie: React.FC<{ value: number; player: Player }> = ({ value, player }) => {
  const pips = MINI_PIP_LAYOUTS[value] ?? MINI_PIP_LAYOUTS[1];
  return (
    <span className={`ma-mini-die ${player === 'WHITE' ? 'ma-mini-die-white' : 'ma-mini-die-black'}`}>
      {Array.from({ length: 9 }, (_, i) => (
        <span key={i} className={`ma-mini-pip ${pips.includes(i) ? 'on' : ''}`} />
      ))}
    </span>
  );
};

export const MatchAnalysisView: React.FC<MatchAnalysisViewProps> = ({
  analysis,
  boardTheme,
  onClose,
  onToggleStar,
  onDownloadMat,
}) => {
  const userPlayer: Player = analysis.userPerspective;
  const oppPlayer: Player = userPlayer === 'WHITE' ? 'BLACK' : 'WHITE';

  const allMoves = useMemo(() => {
    const list: AnalyzedMoveEntry[] = [];
    for (const g of analysis.games) {
      for (const m of g.moves) {
        list.push(m);
      }
    }
    return list;
  }, [analysis.games]);

  const userQuickMoves = useMemo(
    () => allMoves.filter((m) => m.player === userPlayer && (m.isMistake || m.isBlunder)),
    [allMoves, userPlayer],
  );
  const oppQuickMoves = useMemo(
    () => allMoves.filter((m) => m.player === oppPlayer && (m.isMistake || m.isBlunder)),
    [allMoves, oppPlayer],
  );

  const [viewFilter, setViewFilter] = useState<string>(() =>
    userQuickMoves.length > 0 ? 'quick' : analysis.games.length > 0 ? `game-${analysis.games[0].gameNumber}` : 'quick',
  );
  const [evalTab, setEvalTab] = useState<'checker' | 'cube'>('checker');
  const [showArrows, setShowArrows] = useState<boolean>(true);
  const [flipped, setFlipped] = useState<boolean>(userPlayer === 'BLACK');
  const [coachOpen, setCoachOpen] = useState<boolean>(false);
  const [infoOpen, setInfoOpen] = useState<boolean>(false);
  const [turnDetailCache, setTurnDetailCache] = useState<Record<string, AnalyzedMoveEntry>>({});
  const [turnDetailLoading, setTurnDetailLoading] = useState<boolean>(false);
  const [turnDetailError, setTurnDetailError] = useState<string | null>(null);
  const activeMoveRef = useRef<HTMLButtonElement | null>(null);

  const filteredMoves = useMemo(() => {
    if (viewFilter === 'quick') return userQuickMoves;
    if (viewFilter === 'opp-quick') return oppQuickMoves;
    const match = /^game-(\d+)$/.exec(viewFilter);
    if (match) {
      const gn = Number(match[1]);
      const game = analysis.games.find((g) => g.gameNumber === gn);
      return game ? game.moves : [];
    }
    return allMoves;
  }, [viewFilter, userQuickMoves, oppQuickMoves, analysis.games, allMoves]);

  const [selectedMoveId, setSelectedMoveId] = useState<string | null>(() =>
    filteredMoves.length > 0 ? filteredMoves[0].id : null,
  );
  const [selectedCandidateIdx, setSelectedCandidateIdx] = useState<number | null>(null);

  // Keep selectedMoveId valid when filter changes
  useEffect(() => {
    if (filteredMoves.length === 0) {
      setSelectedMoveId(null);
      return;
    }
    if (!filteredMoves.some((m) => m.id === selectedMoveId)) {
      setSelectedMoveId(filteredMoves[0].id);
      setSelectedCandidateIdx(null);
    }
  }, [filteredMoves, selectedMoveId]);

  const baseMove = useMemo(
    () => filteredMoves.find((m) => m.id === selectedMoveId) ?? null,
    [filteredMoves, selectedMoveId],
  );

  const selectedMove = baseMove ? (turnDetailCache[baseMove.id] ?? baseMove) : null;

  // Auto-switch evaluation tab to match move type when selecting a new move
  useEffect(() => {
    if (!baseMove) return;
    if (baseMove.kind !== 'CHECKER') {
      setEvalTab('cube');
    } else {
      setEvalTab('checker');
    }
    setSelectedCandidateIdx(null);
    setTurnDetailError(null);
  }, [baseMove?.id]); // eslint-disable-line react-hooks/exhaustive-deps

  // Scroll active move row into view
  useEffect(() => {
    activeMoveRef.current?.scrollIntoView({ block: 'nearest' });
  }, [selectedMoveId]);

  // Keyboard navigation
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.target instanceof HTMLInputElement || e.target instanceof HTMLSelectElement) return;
      if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
        if (filteredMoves.length === 0) return;
        e.preventDefault();
        const curIdx = filteredMoves.findIndex((m) => m.id === selectedMoveId);
        const nextIdx =
          e.key === 'ArrowDown'
            ? Math.min(filteredMoves.length - 1, curIdx + 1)
            : Math.max(0, curIdx - 1);
        setSelectedMoveId(filteredMoves[nextIdx].id);
      } else if (e.key === 'Escape' && infoOpen) {
        setInfoOpen(false);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [filteredMoves, selectedMoveId, infoOpen]);

  const fetchTurnDetail = async (move: AnalyzedMoveEntry, plies: number, withExplanation: boolean) => {
    setTurnDetailLoading(true);
    setTurnDetailError(null);
    try {
      const detailed = await getMatchTurnDetail(analysis.matchId, move.gameNumber, move.eventIndex, {
        plies,
        includeExplanation: withExplanation,
      });
      setTurnDetailCache((prev) => ({ ...prev, [move.id]: detailed }));
    } catch (err) {
      setTurnDetailError(err instanceof Error ? err.message : 'Failed to load detailed analysis');
    } finally {
      setTurnDetailLoading(false);
    }
  };

  const handleToggleCoach = () => {
    const next = !coachOpen;
    setCoachOpen(next);
    if (next && selectedMove && !selectedMove.explanation && !turnDetailLoading) {
      void fetchTurnDetail(selectedMove, Math.max(selectedMove.plies, 1), true);
    }
  };

  const handleTogglePly = () => {
    if (!selectedMove || turnDetailLoading) return;
    const nextPlies = selectedMove.plies >= 1 ? 0 : 1;
    void fetchTurnDetail(selectedMove, nextPlies, Boolean(selectedMove.explanation) || coachOpen);
  };

  const selectMoveByOffset = (delta: number) => {
    if (filteredMoves.length === 0) return;
    const curIdx = filteredMoves.findIndex((m) => m.id === selectedMoveId);
    const nextIdx = Math.max(0, Math.min(filteredMoves.length - 1, curIdx + delta));
    setSelectedMoveId(filteredMoves[nextIdx].id);
  };

  // Determine active candidate for board arrows
  const activeCandidate: CandidateMoveDto | null = useMemo(() => {
    if (!selectedMove || selectedMove.kind !== 'CHECKER' || selectedMove.topMoves.length === 0) {
      return null;
    }
    if (selectedCandidateIdx !== null && selectedMove.topMoves[selectedCandidateIdx]) {
      return selectedMove.topMoves[selectedCandidateIdx];
    }
    return selectedMove.playedMove ?? selectedMove.topMoves[0];
  }, [selectedMove, selectedCandidateIdx]);

  const arrowMoves: MoveOption[] = useMemo(() => {
    if (evalTab !== 'checker' || !selectedMove || selectedMove.kind !== 'CHECKER') return [];
    return activeCandidate?.moves ?? [];
  }, [evalTab, selectedMove, activeCandidate]);

  const arrowTone: 'best' | 'mistake' | 'blunder' = useMemo(() => {
    if (!activeCandidate || !selectedMove) return 'best';
    if (activeCandidate.rank === 1 || activeCandidate.equityDiff > -0.04) return 'best';
    if (activeCandidate.equityDiff <= -0.08) return 'blunder';
    return 'mistake';
  }, [activeCandidate, selectedMove]);

  const playedIdx = selectedMove
    ? selectedMove.topMoves.findIndex((c) => c.isPlayed)
    : -1;
  const bestIdx = selectedMove
    ? selectedMove.topMoves.findIndex((c) => c.rank === 1)
    : -1;

  const userStats = userPlayer === 'WHITE' ? analysis.whiteStats : analysis.blackStats;
  const oppStats = oppPlayer === 'WHITE' ? analysis.whiteStats : analysis.blackStats;

  const curIdx = filteredMoves.findIndex((m) => m.id === selectedMoveId);

  return (
    <div className="match-analysis-view">
      <div className="ma-topbar">
        <div className="ma-topbar-left">
          <button type="button" className="btn ma-back-btn" onClick={onClose}>
            ← Match History
          </button>
          <span className="ma-match-badge">
            {analysis.matchLength} pt match · {analysis.whiteStats.name} {analysis.whiteScore}–{analysis.blackScore} {analysis.blackStats.name}
          </span>
        </div>
        <div className="ma-topbar-right">
          <button
            type="button"
            className="btn ma-icon-btn"
            onClick={() => setFlipped((f) => !f)}
            title="Flip board perspective"
          >
            ⇅ Flip
          </button>
          <button
            type="button"
            className="ma-close-btn"
            onClick={onClose}
            aria-label="Close match analysis"
            title="Back to Match History"
          >
            ×
          </button>
        </div>
      </div>

      <div className="ma-layout">
        {/* Left Sidebar */}
        <aside className="ma-sidebar">
          <div className="ma-card ma-moves-card">
            <div className="ma-filter-row">
              <select
                className="ma-dropdown"
                value={viewFilter}
                onChange={(e) => setViewFilter(e.target.value)}
                aria-label="Analysis filter"
              >
                <option value="quick">
                  Quick Analysis ({userQuickMoves.length})
                </option>
                {analysis.games.map((g) => (
                  <option key={g.gameNumber} value={`game-${g.gameNumber}`}>
                    Game {g.gameNumber} ({g.startWhiteScore}-{g.startBlackScore})
                  </option>
                ))}
                <option value="opp-quick">
                  Opp. Quick Analysis ({oppQuickMoves.length})
                </option>
              </select>

              <button
                type="button"
                className="ma-square-btn"
                onClick={() => setInfoOpen((v) => !v)}
                title="Match stats & info"
                aria-label="Match info"
              >
                i
              </button>
              <button
                type="button"
                className={`ma-square-btn ma-star-btn ${analysis.starred ? 'starred' : ''}`}
                onClick={onToggleStar}
                title={analysis.starred ? 'Unstar match' : 'Star match'}
                aria-label={analysis.starred ? 'Unstar match' : 'Star match'}
              >
                {analysis.starred ? '★' : '☆'}
              </button>
            </div>

            <div className="ma-players-bar">
              <div className="ma-player-chip">
                <span className={`dot ${userPlayer === 'WHITE' ? 'dot-white' : 'dot-black'}`} />
                <span className="ma-player-name">{userStats.name}</span>
                <span className="ma-player-pr">{userStats.pr.toFixed(1)}</span>
              </div>
              <div className="ma-player-chip">
                <span className={`dot ${oppPlayer === 'WHITE' ? 'dot-white' : 'dot-black'}`} />
                <span className="ma-player-name">{oppStats.name}</span>
                <span className="ma-player-pr">{oppStats.pr.toFixed(1)}</span>
              </div>
            </div>

            <div className="ma-move-list" role="listbox" aria-label="Match moves">
              {filteredMoves.length === 0 ? (
                <div className="ma-empty-moves">
                  {viewFilter === 'quick' || viewFilter === 'opp-quick'
                    ? 'No mistakes or blunders found! Switch to Game 1 to browse all moves.'
                    : 'No moves recorded in this game.'}
                </div>
              ) : (
                filteredMoves.map((move) => {
                  const isActive = move.id === selectedMoveId;
                  const dotCls = severityDotClass(move);
                  return (
                    <button
                      key={move.id}
                      ref={isActive ? activeMoveRef : null}
                      type="button"
                      role="option"
                      aria-selected={isActive}
                      className={`ma-move-row ${isActive ? 'active' : ''}`}
                      onClick={() => setSelectedMoveId(move.id)}
                    >
                      <span className="ma-move-left">
                        {move.kind === 'CHECKER' && move.dice.length >= 2 ? (
                          <span className="ma-mini-dice">
                            <MiniDie value={move.dice[0]} player={move.player} />
                            <MiniDie value={move.dice[1]} player={move.player} />
                          </span>
                        ) : (
                          <span className={`ma-cube-pill ${move.player === 'WHITE' ? 'cube-pill-white' : 'cube-pill-black'}`}>
                            {move.kind === 'DOUBLE' ? `${Math.max(1, move.cubeValue) * 2}×` : move.kind}
                          </span>
                        )}
                        <span className="ma-move-notation">{move.playedNotation}</span>
                      </span>
                      <span className="ma-move-right">
                        {dotCls ? <span className={`ma-severity-dot ${dotCls}`} /> : null}
                      </span>
                    </button>
                  );
                })
              )}
            </div>
          </div>

          {/* Evaluation Card */}
          <div className="ma-card ma-eval-card">
            {!selectedMove ? (
              <div className="ma-empty-eval">Select a move to inspect GNU Backgammon evaluation.</div>
            ) : evalTab === 'checker' ? (
              <div className="ma-candidates">
                {selectedMove.kind !== 'CHECKER' ? (
                  <div className="ma-empty-eval">This is a cube decision. Switch to the Cube tab to view equity analysis.</div>
                ) : selectedMove.topMoves.length === 0 ? (
                  <div className="ma-empty-eval">
                    {selectedMove.forcedMove ? 'Cannot move (forced pass).' : 'No candidate moves available.'}
                  </div>
                ) : (
                  selectedMove.topMoves.map((cand, idx) => {
                    const isSelected = activeCandidate
                      ? cand.rank === activeCandidate.rank && cand.notation === activeCandidate.notation
                      : false;
                    const sevClass = candidateSeverityClass(cand, cand.rank === 1);
                    const moverColorClass = selectedMove.player === 'WHITE' ? 'dot-white' : 'dot-black';
                    const oppColorClass = selectedMove.player === 'WHITE' ? 'dot-black' : 'dot-white';
                    return (
                      <button
                        key={`${cand.rank}-${cand.notation}`}
                        type="button"
                        className={`ma-cand-row ${isSelected ? 'selected' : ''}`}
                        onClick={() => setSelectedCandidateIdx(idx)}
                      >
                        <div className="ma-cand-top">
                          <span className="ma-cand-title">
                            {cand.isPlayed ? (
                              <span className={`ma-cand-dot ${sevClass}`} />
                            ) : (
                              <span className="ma-cand-rank">{cand.rank}</span>
                            )}
                            <span className="ma-cand-notation">{cand.notation}</span>
                            {cand.isPlayed ? (
                              <span className="ma-played-icon" title="Played move">●</span>
                            ) : null}
                          </span>
                          <span className="ma-cand-eq">
                            {cand.rank === 1 ? formatEq(cand.equity) : formatDiff(cand.equityDiff)}
                          </span>
                        </div>
                        <div className="ma-cand-probs">
                          <span>
                            <span className={`ma-prob-dot ${moverColorClass}`} />
                            {formatPct(cand.winProb)} (G:{formatPct(cand.gammonProb)} B:{formatPct(cand.backgammonProb)})
                          </span>
                          <span>
                            <span className={`ma-prob-dot ${oppColorClass}`} />
                            {formatPct(cand.loseProb)} (G:{formatPct(cand.loseGammonProb)} B:{formatPct(cand.loseBackgammonProb)})
                          </span>
                        </div>
                      </button>
                    );
                  })
                )}
              </div>
            ) : (
              <div className="ma-cube-eval">
                <div className="ma-cube-header">
                  <span className="ma-cube-badge">{selectedMove.cubeAnalysis.proposedCubeValue}</span>
                  <span className="ma-cube-status">
                    {selectedMove.cubeAnalysis.cubeAvailable
                      ? selectedMove.cubeAnalysis.bestAction
                      : selectedMove.cubeAnalysis.unavailableReason ?? 'Cube unavailable'}
                  </span>
                </div>
                <div className="ma-cube-options">
                  {selectedMove.cubeAnalysis.options.map((opt) => (
                    <div
                      key={opt.action}
                      className={`ma-cube-opt ${opt.isPlayed ? 'played' : ''} ${opt.isBest ? 'best' : ''}`}
                    >
                      <span className="ma-cube-opt-label">
                        {opt.label}
                        {opt.isPlayed ? <span className="ma-played-icon" title="Played action"> ●</span> : null}
                      </span>
                      <span className="ma-cube-opt-eq">
                        <strong>{formatEq(opt.equity)}</strong>
                        {!opt.isBest ? <span className="ma-cube-opt-diff">{formatDiff(opt.equityDiff)}</span> : null}
                      </span>
                    </div>
                  ))}
                </div>
                <div className="ma-cube-probs">
                  <div>
                    <span className={`ma-prob-dot ${selectedMove.player === 'WHITE' ? 'dot-black' : 'dot-white'}`} />
                    {formatPct(selectedMove.cubeAnalysis.loseProb)} (G:{formatPct(selectedMove.cubeAnalysis.loseGammonProb)} B:{formatPct(selectedMove.cubeAnalysis.loseBackgammonProb)})
                  </div>
                  <div>
                    <span className={`ma-prob-dot ${selectedMove.player === 'WHITE' ? 'dot-white' : 'dot-black'}`} />
                    {formatPct(selectedMove.cubeAnalysis.winProb)} (G:{formatPct(selectedMove.cubeAnalysis.winGammonProb)} B:{formatPct(selectedMove.cubeAnalysis.winBackgammonProb)})
                  </div>
                </div>
              </div>
            )}

            {/* Bottom Toolbar */}
            <div className="ma-toolbar">
              <div className="ma-tab-toggle">
                <button
                  type="button"
                  className={`ma-tab-btn ${evalTab === 'checker' ? 'active' : ''}`}
                  onClick={() => setEvalTab('checker')}
                >
                  Checker
                </button>
                <button
                  type="button"
                  className={`ma-tab-btn ${evalTab === 'cube' ? 'active' : ''}`}
                  onClick={() => setEvalTab('cube')}
                >
                  Cube
                </button>
              </div>
              <div className="ma-tool-actions">
                <button
                  type="button"
                  className={`ma-coach-btn ${coachOpen ? 'active' : ''}`}
                  onClick={handleToggleCoach}
                  disabled={!selectedMove}
                >
                  {turnDetailLoading && coachOpen ? '…' : 'COACH'}
                </button>
                <button
                  type="button"
                  className={`ma-mini-tool-btn ${selectedMove && selectedMove.plies >= 1 ? 'active' : ''}`}
                  onClick={handleTogglePly}
                  disabled={!selectedMove || turnDetailLoading}
                  title="Toggle 0-ply / 1-ply evaluation for selected move"
                >
                  {selectedMove ? `${selectedMove.plies}P` : '0P'}
                </button>
                <button
                  type="button"
                  className={`ma-mini-tool-btn ${showArrows ? 'active' : ''}`}
                  onClick={() => setShowArrows((v) => !v)}
                  title={showArrows ? 'Hide move arrows' : 'Show move arrows'}
                >
                  ⤢
                </button>
              </div>
            </div>
          </div>
        </aside>

        {/* Right Board Area */}
        <main className="ma-main">
          {selectedMove ? (
            <>
              <AnalysisBoard
                board={selectedMove.boardBefore}
                boardTheme={boardTheme}
                matchLength={analysis.matchLength}
                whiteScore={selectedMove.whiteScore}
                blackScore={selectedMove.blackScore}
                whitePipCount={selectedMove.whitePipCount}
                blackPipCount={selectedMove.blackPipCount}
                cubeValue={selectedMove.cubeValue}
                cubeOwner={selectedMove.cubeOwner}
                crawfordGame={selectedMove.crawfordGame}
                activePlayer={selectedMove.player}
                dice={selectedMove.dice}
                showDice={evalTab === 'checker' && selectedMove.kind === 'CHECKER'}
                arrowMoves={arrowMoves}
                arrowTone={arrowTone}
                showArrows={showArrows && evalTab === 'checker'}
                flipped={flipped}
              />

              {/* Bottom PLAYED / BEST bar */}
              <div className="ma-bottom-bar">
                <button
                  type="button"
                  className="ma-nav-btn"
                  onClick={() => selectMoveByOffset(-1)}
                  disabled={curIdx <= 0}
                  aria-label="Previous move"
                >
                  ‹
                </button>

                <button
                  type="button"
                  className={`ma-summary-pill ${
                    selectedMove.kind === 'CHECKER' && selectedCandidateIdx === playedIdx ? 'active' : ''
                  }`}
                  onClick={() => {
                    if (selectedMove.kind === 'CHECKER' && playedIdx >= 0) {
                      setEvalTab('checker');
                      setSelectedCandidateIdx(playedIdx);
                    }
                  }}
                >
                  <span className="ma-summary-left">
                    <span className={`ma-severity-dot ${severityDotClass(selectedMove) ?? 'ma-dot-best'}`} />
                    <span className="ma-summary-notation">{selectedMove.playedNotation}</span>
                    <span className="ma-pill-tag">PLAYED</span>
                  </span>
                  <span className="ma-summary-val">
                    {formatDiff(-Math.max(0, selectedMove.equityLoss))}
                  </span>
                </button>

                <button
                  type="button"
                  className={`ma-summary-pill ma-summary-best ${
                    selectedMove.kind === 'CHECKER' && selectedCandidateIdx === bestIdx ? 'active' : ''
                  }`}
                  onClick={() => {
                    if (selectedMove.kind === 'CHECKER' && bestIdx >= 0) {
                      setEvalTab('checker');
                      setSelectedCandidateIdx(bestIdx);
                    }
                  }}
                >
                  <span className="ma-summary-left">
                    <span className="ma-severity-dot ma-dot-best" />
                    <span className="ma-summary-notation">{selectedMove.bestNotation}</span>
                    <span className="ma-pill-tag tag-best">BEST</span>
                  </span>
                  <span className="ma-summary-val">
                    {selectedMove.bestMove
                      ? formatEq(selectedMove.bestMove.equity)
                      : selectedMove.cubeAnalysis.options.find((o) => o.isBest)
                        ? formatEq(selectedMove.cubeAnalysis.options.find((o) => o.isBest)!.equity)
                        : ''}
                  </span>
                </button>

                <button
                  type="button"
                  className="ma-nav-btn"
                  onClick={() => selectMoveByOffset(1)}
                  disabled={curIdx < 0 || curIdx >= filteredMoves.length - 1}
                  aria-label="Next move"
                >
                  ›
                </button>
              </div>

              {/* Coach Drawer */}
              {coachOpen ? (
                <div className="ma-coach-panel">
                  <div className="ma-coach-header">
                    <strong>GNU Backgammon Coach</strong>
                    <span className="ma-coach-meta">
                      G{selectedMove.gameNumber} · {selectedMove.player} · {selectedMove.plies}-ply
                    </span>
                  </div>
                  {turnDetailLoading ? (
                    <div className="ma-coach-loading">Generating detailed coaching explanation…</div>
                  ) : turnDetailError ? (
                    <div className="ma-coach-error">{turnDetailError}</div>
                  ) : selectedMove.explanation ? (
                    <div className="ma-coach-body">
                      <p className="ma-coach-summary">{selectedMove.explanation.summary}</p>
                      <div className="simple-trio">
                        <div className="simple-card">
                          <div className="simple-card-title">Race</div>
                          <p>{selectedMove.explanation.simple.race}</p>
                        </div>
                        <div className="simple-card">
                          <div className="simple-card-title">Board</div>
                          <p>{selectedMove.explanation.simple.board}</p>
                        </div>
                        <div className="simple-card">
                          <div className="simple-card-title">Threat</div>
                          <p>{selectedMove.explanation.simple.threat}</p>
                        </div>
                      </div>
                      {selectedMove.explanation.reasons.length > 0 ? (
                        <ul className="ma-coach-reasons">
                          {selectedMove.explanation.reasons.map((r, i) => (
                            <li key={i}>{r}</li>
                          ))}
                        </ul>
                      ) : null}
                      {selectedMove.explanation.coachTip ? (
                        <div className="coach-tip">
                          <strong>Coach Tip:</strong> {selectedMove.explanation.coachTip}
                        </div>
                      ) : null}
                    </div>
                  ) : (
                    <div className="ma-coach-loading">Click COACH to load explanation for this move.</div>
                  )}
                </div>
              ) : null}
            </>
          ) : (
            <div className="ma-empty-stage">
              <p>Select a game or move from the left panel to review positions.</p>
            </div>
          )}
        </main>
      </div>

      {/* Match Info Modal */}
      {infoOpen ? (
        <div className="modal-backdrop" onClick={() => setInfoOpen(false)}>
          <div className="ma-info-modal" onClick={(e) => e.stopPropagation()} role="dialog" aria-label="Match analysis summary">
            <div className="ma-info-header">
              <h3>Match Summary</h3>
              <button type="button" className="ma-close-btn" onClick={() => setInfoOpen(false)}>×</button>
            </div>
            <div className="ma-info-grid">
              {[analysis.whiteStats, analysis.blackStats].map((st) => (
                <div key={st.player} className="ma-info-player">
                  <div className="ma-info-player-head">
                    <span className={`dot ${st.player === 'WHITE' ? 'dot-white' : 'dot-black'}`} />
                    <strong>{st.name}</strong>
                    {st.elo ? <span className="ma-info-elo">Elo {st.elo}</span> : null}
                  </div>
                  <div className="ma-info-pr">
                    {st.pr.toFixed(1)} PR <span>({st.skillTier})</span>
                  </div>
                  <div className="ma-info-stats">
                    <div>Checker moves: <strong>{st.totalCheckerMoves}</strong></div>
                    <div>Best moves: <strong>{st.bestMoves}</strong></div>
                    <div>Mistakes / Blunders: <strong>{st.mistakes} / {st.blunders}</strong></div>
                    <div>Checker eq loss: <strong>-{st.totalCheckerLoss.toFixed(3)}</strong></div>
                    <div>Cube decisions: <strong>{st.cubeDecisions}</strong></div>
                    <div>Cube M / B: <strong>{st.cubeMistakes} / {st.cubeBlunders}</strong></div>
                    <div>Cube eq loss: <strong>-{st.totalCubeLoss.toFixed(3)}</strong></div>
                  </div>
                </div>
              ))}
            </div>
            <div className="ma-info-footer">
              <span className="ma-info-meta">
                Analyzed in {analysis.durationMs}ms · {analysis.games.length} game{analysis.games.length === 1 ? '' : 's'}
                {analysis.sourceSite ? ` · ${analysis.sourceSite}` : ''}
              </span>
              <button type="button" className="btn btn-primary" onClick={onDownloadMat}>
                Download .mat
              </button>
            </div>
          </div>
        </div>
      ) : null}
    </div>
  );
};
