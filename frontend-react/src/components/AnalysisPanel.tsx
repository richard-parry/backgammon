import React, { useState } from 'react';
import {
  BlunderLevel,
  BoardPreviewMode,
  CoachingMode,
  DoubleSuggestionResponse,
  MoveAnalysisResponse,
  MoveSuggestionResponse,
} from '../types/game';

export interface AnalysisSessionStats {
  turnsAnalyzed: number;
  blunderCount: number;
  totalEquityLoss: number;
}

interface AnalysisPanelProps {
  coachingMode: CoachingMode;
  onChangeCoachingMode: (mode: CoachingMode) => void;
  analysis: MoveAnalysisResponse | null;
  loading: boolean;
  error: string | null;
  suggestion: MoveSuggestionResponse | null;
  suggestionLoading: boolean;
  suggestionError: string | null;
  showSuggestedMove: boolean;
  onToggleShowSuggestedMove: () => void;
  onRetrySuggest?: () => void;
  doubleSuggestion?: DoubleSuggestionResponse | null;
  doubleSuggestionLoading?: boolean;
  doubleSuggestionError?: string | null;
  showSuggestedDouble?: boolean;
  onToggleShowSuggestedDouble?: () => void;
  onRetryDoubleSuggest?: () => void;
  waitingForDoubleResponse?: boolean;
  waitingForConfirm?: boolean;
  isCpuTurn?: boolean;
  previewMode: BoardPreviewMode;
  onChangePreviewMode: (mode: BoardPreviewMode) => void;
  stats: AnalysisSessionStats;
  showCorrectMove: boolean;
  onToggleShowCorrectMove: () => void;
  onRetryAnalyze?: () => void;
  onExportMat?: () => void;
  onOpenStudyReport?: () => void;
}

type AnalysisTab = 'simple' | 'detailed' | 'raw';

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

function badgeClass(level: BlunderLevel, isBest: boolean, forced: boolean): string {
  if (forced) return 'analysis-badge badge-neutral';
  if (isBest || level === 'NONE') return 'analysis-badge badge-best';
  switch (level) {
    case 'MINOR_MISTAKE':
      return 'analysis-badge badge-minor-mistake';
    case 'MISTAKE':
      return 'analysis-badge badge-mistake';
    case 'BLUNDER':
      return 'analysis-badge badge-blunder';
    case 'HUGE_BLUNDER':
      return 'analysis-badge badge-huge';
  }
}

function badgeText(analysis: MoveAnalysisResponse): string {
  if (analysis.forcedMove) return 'Forced Move';
  if (analysis.isBestMove) return 'Best Move';
  if (analysis.blunderLevel === 'NONE') return 'Good Move';
  return analysis.blunderLabel || analysis.blunderLevel;
}

function formatEq(value: number): string {
  return `${value >= 0 ? '+' : ''}${value.toFixed(3)}`;
}

function formatPct(prob: number): string {
  return `${(prob * 100).toFixed(1)}%`;
}

export const AnalysisPanel: React.FC<AnalysisPanelProps> = ({
  coachingMode,
  onChangeCoachingMode,
  analysis,
  loading,
  error,
  suggestion,
  suggestionLoading,
  suggestionError,
  showSuggestedMove,
  onToggleShowSuggestedMove,
  onRetrySuggest,
  doubleSuggestion = null,
  doubleSuggestionLoading = false,
  doubleSuggestionError = null,
  showSuggestedDouble = false,
  onToggleShowSuggestedDouble,
  onRetryDoubleSuggest,
  waitingForDoubleResponse = false,
  waitingForConfirm = false,
  isCpuTurn = false,
  previewMode,
  onChangePreviewMode,
  stats,
  showCorrectMove,
  onToggleShowCorrectMove,
  onRetryAnalyze,
  onExportMat,
  onOpenStudyReport,
}) => {
  const [activeTab, setActiveTab] = useState<AnalysisTab>('simple');
  const avgLoss = stats.turnsAnalyzed > 0 ? stats.totalEquityLoss / stats.turnsAnalyzed : 0;
  const solutionVisible = Boolean(
    analysis && (showCorrectMove || analysis.isBestMove || analysis.forcedMove),
  );
  const canToggleSolution = Boolean(
    analysis && !analysis.isBestMove && !analysis.forcedMove,
  );

  return (
    <section className="analysis-panel" aria-label="GNU Backgammon move analysis">
      <div className="analysis-header">
        <div className="analysis-title-group">
          <div className="analysis-title-row">
            <h2 className="analysis-title">GNU Backgammon</h2>
            <div className="segmented-control analysis-mode-toggle" role="group" aria-label="Coaching mode">
              <button
                type="button"
                className={`segmented-btn ${coachingMode === 'ANALYSIS' ? 'segmented-btn-active' : ''}`}
                onClick={() => onChangeCoachingMode('ANALYSIS')}
                aria-pressed={coachingMode === 'ANALYSIS'}
              >
                Analysis
              </button>
              <button
                type="button"
                className={`segmented-btn ${coachingMode === 'TRAINING' ? 'segmented-btn-active' : ''}`}
                onClick={() => onChangeCoachingMode('TRAINING')}
                aria-pressed={coachingMode === 'TRAINING'}
              >
                Training
              </button>
            </div>
          </div>
          {analysis && coachingMode !== 'TRAINING' ? (
            <div className="analysis-meta">
              <span className="meta-pill">
                Turn {analysis.turnNumber} · {analysis.player}
              </span>
              <span className="meta-pill">
                Roll {analysis.dice.join('-')}
              </span>
              <span className="meta-pill meta-pill-type">
                {POSITION_TYPE_LABELS[analysis.positionType] ?? analysis.positionType}
              </span>
              <span className="meta-pill">
                {analysis.plies}-ply · {analysis.durationMs}ms
              </span>
            </div>
          ) : null}
        </div>

        <div className="analysis-stats-bar">
          <div className="stat-chip">
            <span className="stat-label">Analyzed</span>
            <span className="stat-value">{stats.turnsAnalyzed}</span>
          </div>
          <div className="stat-chip">
            <span className="stat-label">Blunders</span>
            <span className={`stat-value ${stats.blunderCount > 0 ? 'stat-danger' : ''}`}>
              {stats.blunderCount}
            </span>
          </div>
          <div className="stat-chip">
            <span className="stat-label">Avg Loss</span>
            <span className="stat-value">{avgLoss.toFixed(3)}</span>
          </div>
          {analysis && coachingMode !== 'TRAINING' ? (
            <span className={badgeClass(analysis.blunderLevel, analysis.isBestMove, analysis.forcedMove)}>
              {badgeText(analysis)}
            </span>
          ) : null}
          {onExportMat ? (
            <button
              type="button"
              className="btn export-mat-btn"
              onClick={onExportMat}
              title="Download match in Jellyfish .mat format"
            >
              Export .mat
            </button>
          ) : null}
          {onOpenStudyReport ? (
            <button
              type="button"
              className="btn export-mat-btn"
              onClick={onOpenStudyReport}
              title="Generate Post-Match Study Report with Gemini"
            >
              Study Report
            </button>
          ) : null}
        </div>
      </div>

      {coachingMode === 'TRAINING' ? (
        (() => {
          const showingDoubleHints = Boolean(
            waitingForDoubleResponse ||
              doubleSuggestion ||
              doubleSuggestionLoading ||
              doubleSuggestionError,
          );
          if (showingDoubleHints) {
            return (
              <div className="training-suggestion-card" aria-label="Double decision training hints">
                <div className="training-header">
                  <span className="training-badge badge-training">
                    Double Decision · Hints
                  </span>
                  {doubleSuggestion ? (
                    <div className="training-header-right">
                      <span className="meta-pill">
                        Cube {doubleSuggestion.currentCubeValue} → {doubleSuggestion.proposedCubeValue}
                      </span>
                      {onToggleShowSuggestedDouble ? (
                        <label className="solution-toggle-row training-toggle-row">
                          <span className="solution-toggle-label">Show Suggested Decision</span>
                          <button
                            type="button"
                            role="switch"
                            aria-checked={showSuggestedDouble}
                            aria-label="Show suggested double decision"
                            className={`toggle-switch ${showSuggestedDouble ? 'toggle-on' : ''}`}
                            onClick={onToggleShowSuggestedDouble}
                          >
                            <span className="toggle-thumb" />
                          </button>
                        </label>
                      ) : null}
                    </div>
                  ) : null}
                </div>

                {doubleSuggestionLoading ? (
                  <div className="analysis-loading training-loading">
                    <span className="analysis-spinner" aria-hidden="true" />
                    <span>Analyzing double offer for training hints...</span>
                  </div>
                ) : doubleSuggestionError ? (
                  <div className="analysis-error" role="alert">
                    <span>Double hints unavailable: {doubleSuggestionError}</span>
                    {onRetryDoubleSuggest ? (
                      <button type="button" className="btn error-action-btn" onClick={onRetryDoubleSuggest}>
                        Retry
                      </button>
                    ) : null}
                  </div>
                ) : doubleSuggestion ? (
                  <div className="training-body">
                    <div className="training-section-label">What to look for</div>
                    <ul className="training-reasons training-hints-list">
                      {(doubleSuggestion.hints.length > 0
                        ? doubleSuggestion.hints
                        : ['Compare the pip count, gammon risk, and your counterplay before deciding.']
                      ).map((hint, idx) => (
                        <li key={idx}>{hint}</li>
                      ))}
                    </ul>

                    {showSuggestedDouble ? (
                      <div className="training-revealed-block">
                        <div className="training-move-row">
                          <div
                            className={`training-double-verdict ${doubleSuggestion.recommendedTake ? 'verdict-take' : 'verdict-pass'}`}
                          >
                            {doubleSuggestion.recommendedTake ? 'Take' : 'Pass (Drop)'}
                          </div>
                          {doubleSuggestion.borderline ? (
                            <span className="meta-pill">Close decision</span>
                          ) : null}
                        </div>

                        <div className="move-card-metrics">
                          <span>Take Eq: <strong>{formatEq(doubleSuggestion.takeEquity)}</strong></span>
                          <span>Pass Eq: <strong>{formatEq(doubleSuggestion.passEquity)}</strong></span>
                          <span>Win: <strong>{formatPct(doubleSuggestion.winProb)}</strong></span>
                          <span>Lose G: <strong>{formatPct(doubleSuggestion.loseGammonProb)}</strong></span>
                          {doubleSuggestion.winGammonProb >= 0.005 ? (
                            <span>Win G: <strong>{formatPct(doubleSuggestion.winGammonProb)}</strong></span>
                          ) : null}
                        </div>

                        {doubleSuggestion.reasons.length > 0 ? (
                          <ul className="training-reasons">
                            {doubleSuggestion.reasons.map((reason, idx) => (
                              <li key={idx}>{reason}</li>
                            ))}
                          </ul>
                        ) : null}
                      </div>
                    ) : null}
                  </div>
                ) : (
                  <div className="training-idle">
                    Evaluating the double offer for training hints...
                  </div>
                )}
              </div>
            );
          }

          return (
            <div className="training-suggestion-card" aria-label="Training hints">
              <div className="training-header">
                <span className={`training-badge ${suggestion?.forcedMove ? 'badge-neutral' : 'badge-training'}`}>
                  {suggestion
                    ? suggestion.forcedMove
                      ? 'Current Move · Forced'
                      : 'Current Move · Hints'
                    : 'Current Move'}
                </span>
                {suggestion ? (
                  <div className="training-header-right">
                    <span className="meta-pill">
                      Dice {suggestion.remainingDice.join('-')}
                    </span>
                    <label className="solution-toggle-row training-toggle-row">
                      <span className="solution-toggle-label">Show Suggested Move</span>
                      <button
                        type="button"
                        role="switch"
                        aria-checked={showSuggestedMove}
                        aria-label="Show suggested move"
                        className={`toggle-switch ${showSuggestedMove ? 'toggle-on' : ''}`}
                        onClick={onToggleShowSuggestedMove}
                      >
                        <span className="toggle-thumb" />
                      </button>
                    </label>
                  </div>
                ) : null}
              </div>

              {suggestionLoading ? (
                <div className="analysis-loading training-loading">
                  <span className="analysis-spinner" aria-hidden="true" />
                  <span>Analyzing position for training hints...</span>
                </div>
              ) : suggestionError ? (
                <div className="analysis-error" role="alert">
                  <span>Hints unavailable: {suggestionError}</span>
                  {onRetrySuggest ? (
                    <button type="button" className="btn error-action-btn" onClick={onRetrySuggest}>
                      Retry
                    </button>
                  ) : null}
                </div>
              ) : suggestion ? (
                <div className="training-body">
                  <div className="training-section-label">What to think about</div>
                  <ul className="training-reasons training-hints-list">
                    {(suggestion.hints.length > 0 ? suggestion.hints : ['Balance point-making, safety, and racing pips.']).map((hint, idx) => (
                      <li key={idx}>{hint}</li>
                    ))}
                  </ul>

                  {showSuggestedMove ? (
                    <div className="training-revealed-block">
                      <div className="training-move-row">
                        <div className="training-move-notation">{suggestion.bestMove.notation}</div>
                        <button
                          type="button"
                          className={`preview-btn ${previewMode === 'suggested' ? 'preview-btn-active' : ''}`}
                          onClick={() => onChangePreviewMode(previewMode === 'suggested' ? 'live' : 'suggested')}
                        >
                          {previewMode === 'suggested' ? 'Back to Live' : 'Preview Move'}
                        </button>
                      </div>

                      <div className="move-card-metrics">
                        <span>Eq: <strong>{formatEq(suggestion.bestMove.equity)}</strong></span>
                        <span>Win: <strong>{formatPct(suggestion.bestMove.winProb)}</strong></span>
                        <span>G: <strong>{formatPct(suggestion.bestMove.gammonProb)}</strong></span>
                      </div>

                      {suggestion.reasons.length > 0 ? (
                        <ul className="training-reasons">
                          {suggestion.reasons.map((reason, idx) => (
                            <li key={idx}>{reason}</li>
                          ))}
                        </ul>
                      ) : null}

                      {suggestion.topMoves.length > 1 ? (
                        <div className="training-alts">
                          <span className="training-alts-label">Alternatives:</span>
                          {suggestion.topMoves.slice(1).map((cand) => (
                            <span key={`${cand.rank}-${cand.notation}`} className="training-alt-item">
                              #{cand.rank} <strong>{cand.notation}</strong> ({cand.equityDiff > -0.0005 ? '0.000' : cand.equityDiff.toFixed(3)})
                            </span>
                          ))}
                        </div>
                      ) : null}
                    </div>
                  ) : null}
                </div>
              ) : (
                <div className="training-idle">
                  {isCpuTurn
                    ? 'Waiting for CPU turn...'
                    : waitingForConfirm
                      ? 'Confirm or undo your move to see post-turn analysis.'
                      : 'Roll the dice to see what to think about before you move.'}
                </div>
              )}
            </div>
          );
        })()
      ) : null}

      {loading ? (
        <div className="analysis-loading">
          <span className="analysis-spinner" aria-hidden="true" />
          <span>
            {coachingMode === 'TRAINING'
              ? 'Analyzing your previous move...'
              : 'Running GNU Backgammon neural network analysis...'}
          </span>
        </div>
      ) : null}

      {error ? (
        <div className="analysis-error" role="alert">
          <span>Analysis unavailable: {error}</span>
          {onRetryAnalyze ? (
            <button type="button" className="btn error-action-btn" onClick={onRetryAnalyze}>
              Retry
            </button>
          ) : null}
        </div>
      ) : null}

      {!analysis && !loading && !error && coachingMode !== 'TRAINING' ? (
        <div className="analysis-empty">
          Confirm your first turn to see real-time GNU Backgammon equity evaluation, blunder detection, and coaching explanations.
        </div>
      ) : null}

      {analysis ? (
        <div className={coachingMode === 'TRAINING' ? 'analysis-body previous-move-section' : 'analysis-body'}>
          {coachingMode === 'TRAINING' ? (
            <div className="previous-move-header">
              <div className="previous-move-title-group">
                <h3 className="previous-move-heading">Previous Move Analysis</h3>
                {suggestion || suggestionLoading ? (
                  <span className="previous-move-note">
                    For your last confirmed move — not the current roll
                  </span>
                ) : null}
                <div className="analysis-meta">
                  <span className="meta-pill">
                    Turn {analysis.turnNumber} · {analysis.player}
                  </span>
                  <span className="meta-pill">
                    Roll {analysis.dice.join('-')}
                  </span>
                  <span className="meta-pill meta-pill-type">
                    {POSITION_TYPE_LABELS[analysis.positionType] ?? analysis.positionType}
                  </span>
                  <span className="meta-pill">
                    {analysis.plies}-ply · {analysis.durationMs}ms
                  </span>
                </div>
              </div>
              <span className={badgeClass(analysis.blunderLevel, analysis.isBestMove, analysis.forcedMove)}>
                {badgeText(analysis)}
              </span>
            </div>
          ) : null}

          {/* Played vs Best Move Summary Row */}
          <div className="move-compare-grid">
            <div className={`move-card ${analysis.isBlunder ? 'move-card-blunder' : analysis.isMistake ? 'move-card-mistake' : analysis.isBestMove ? 'move-card-best' : ''}`}>
              <div className="move-card-label">
                {coachingMode === 'TRAINING' ? 'Previous Move' : 'Your Move'}
              </div>
              <div className="move-card-notation">{analysis.playedMove.notation}</div>
              <div className="move-card-metrics">
                <span>Eq: <strong>{formatEq(analysis.playedMove.equity)}</strong></span>
                <span>Win: <strong>{formatPct(analysis.playedMove.winProb)}</strong></span>
                <span>G: <strong>{formatPct(analysis.playedMove.gammonProb)}</strong></span>
              </div>
            </div>

            <div className="move-card move-card-loss">
              <div className="move-card-label">Equity Loss</div>
              <div className={`move-card-loss-val ${analysis.isBlunder ? 'loss-bad' : analysis.equityLoss < 0.02 ? 'loss-good' : 'loss-mid'}`}>
                {analysis.equityLoss < 0.0005 ? '0.000' : `-${analysis.equityLoss.toFixed(3)}`}
              </div>
              <div className="move-card-metrics">
                <span>Threshold: {analysis.blunderThreshold.toFixed(2)}</span>
              </div>
            </div>

            {solutionVisible ? (
              <div className="move-card move-card-best">
                <div className="move-card-label">GNUbg Best Move</div>
                <div className="move-card-notation">{analysis.bestMove.notation}</div>
                <div className="move-card-metrics">
                  <span>Eq: <strong>{formatEq(analysis.bestMove.equity)}</strong></span>
                  <span>Win: <strong>{formatPct(analysis.bestMove.winProb)}</strong></span>
                  <span>G: <strong>{formatPct(analysis.bestMove.gammonProb)}</strong></span>
                </div>
              </div>
            ) : (
              <div className="move-card move-card-hidden">
                <div className="move-card-label">GNUbg Best Move</div>
                <div className="move-card-notation move-hidden-label">Hidden</div>
                <div className="move-card-metrics">
                  <span>Toggle &ldquo;Show Correct Move&rdquo; to reveal</span>
                </div>
              </div>
            )}
          </div>

          {/* Board Preview Switcher + Show Correct Move Toggle */}
          <div className="analysis-toolbar">
            <div className="preview-bar" role="group" aria-label="Board position preview">
              <span className="preview-bar-label">Board Preview:</span>
              {([
                ['live', 'Live Board'],
                ['original', 'Before Move'],
                ['played', 'After Played'],
                ...(solutionVisible ? ([['best', 'After Best']] as [BoardPreviewMode, string][]) : []),
              ] as [BoardPreviewMode, string][]).map(([mode, label]) => (
                <button
                  key={mode}
                  type="button"
                  className={`preview-btn ${previewMode === mode ? 'preview-btn-active' : ''}`}
                  onClick={() => onChangePreviewMode(mode)}
                >
                  {label}
                </button>
              ))}
            </div>

            {canToggleSolution ? (
              <label className="solution-toggle-row">
                <span className="solution-toggle-label">Show Correct Move</span>
                <button
                  type="button"
                  role="switch"
                  aria-checked={showCorrectMove}
                  aria-label="Show correct move"
                  className={`toggle-switch ${showCorrectMove ? 'toggle-on' : ''}`}
                  onClick={onToggleShowCorrectMove}
                >
                  <span className="toggle-thumb" />
                </button>
              </label>
            ) : null}
          </div>

          {/* Tabs */}
          <div className="analysis-tabs" role="tablist">
            <button
              type="button"
              role="tab"
              aria-selected={activeTab === 'simple'}
              className={`analysis-tab ${activeTab === 'simple' ? 'analysis-tab-active' : ''}`}
              onClick={() => setActiveTab('simple')}
            >
              Simple Coach
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={activeTab === 'detailed'}
              className={`analysis-tab ${activeTab === 'detailed' ? 'analysis-tab-active' : ''}`}
              onClick={() => setActiveTab('detailed')}
            >
              Detailed &amp; Features
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={activeTab === 'raw'}
              className={`analysis-tab ${activeTab === 'raw' ? 'analysis-tab-active' : ''}`}
              onClick={() => setActiveTab('raw')}
            >
              Top Moves (GNUbg)
            </button>
          </div>

          {activeTab === 'simple' && analysis.explanation ? (
            <div className="tab-content-simple">
              <div className="coach-summary">
                <p>{analysis.explanation.summary}</p>
                <div className="coach-meta">
                  <span className="meta-pill">Coach: {analysis.explanation.provider}</span>
                  <span className="meta-pill">Confidence: {analysis.explanation.confidence}</span>
                </div>
              </div>

              <div className="simple-trio">
                <div className="simple-card">
                  <div className="simple-card-title">Race</div>
                  <p>{analysis.explanation.simple.race}</p>
                </div>
                <div className="simple-card">
                  <div className="simple-card-title">Board</div>
                  <p>{analysis.explanation.simple.board}</p>
                </div>
                <div className="simple-card">
                  <div className="simple-card-title">Threat</div>
                  <p>{analysis.explanation.simple.threat}</p>
                </div>
              </div>

              {!analysis.isBestMove && !analysis.forcedMove && analysis.explanation.bestMoveHint ? (
                <div className="coach-hint">
                  <strong>Hint:</strong> {analysis.explanation.bestMoveHint}
                </div>
              ) : null}

              {analysis.explanation.coachTip ? (
                <div className="coach-tip">
                  <strong>Coach Tip:</strong> {analysis.explanation.coachTip}
                </div>
              ) : null}
            </div>
          ) : null}

          {activeTab === 'detailed' ? (
            <div className="tab-content-detailed">
              {analysis.explanation && analysis.explanation.reasons.length > 0 ? (
                <div className="reasons-block">
                  <h3>Key Strategic Reasons</h3>
                  <ul>
                    {analysis.explanation.reasons.map((reason, idx) => (
                      <li key={idx}>{reason}</li>
                    ))}
                  </ul>
                </div>
              ) : null}

              <div className="features-table-wrap">
                <h3>Feature Comparison (Played vs Best)</h3>
                <table className="features-table">
                  <thead>
                    <tr>
                      <th>Feature</th>
                      <th>Played</th>
                      <th>Best</th>
                      <th>Delta</th>
                    </tr>
                  </thead>
                  <tbody>
                    {analysis.features.deltas
                      .filter((d) => d.notable || d.feature.startsWith('player'))
                      .slice(0, 14)
                      .map((d) => (
                        <tr key={d.feature} className={d.notable ? 'feature-row-notable' : ''}>
                          <td title={FEATURE_TOOLTIPS[d.feature] ?? d.label}>
                            {d.label}
                          </td>
                          <td>{d.playedValue}</td>
                          <td>{d.bestValue}</td>
                          <td className={d.delta === 0 ? 'delta-zero' : 'delta-nonzero'}>
                            {d.delta > 0 ? `+${d.delta}` : d.delta}
                          </td>
                        </tr>
                      ))}
                  </tbody>
                </table>
              </div>
            </div>
          ) : null}

          {activeTab === 'raw' ? (
            <div className="tab-content-raw">
              {solutionVisible ? (
                <table className="candidates-table">
                  <thead>
                    <tr>
                      <th>#</th>
                      <th>Move</th>
                      <th>Equity</th>
                      <th>Diff</th>
                      <th>Win %</th>
                      <th>Win G %</th>
                      <th>Lose G %</th>
                    </tr>
                  </thead>
                  <tbody>
                    {analysis.topMoves.map((cand) => {
                      const rowClass = cand.isPlayed
                        ? cand.rank === 1
                          ? 'cand-row-best cand-row-played'
                          : 'cand-row-played'
                        : cand.rank === 1
                          ? 'cand-row-best'
                          : '';
                      return (
                        <tr key={`${cand.rank}-${cand.notation}`} className={rowClass}>
                          <td>{cand.rank}</td>
                          <td className="cand-notation">
                            {cand.notation}
                            {cand.isPlayed ? <span className="cand-tag tag-played">Played</span> : null}
                            {cand.rank === 1 ? <span className="cand-tag tag-best">Best</span> : null}
                          </td>
                          <td>{formatEq(cand.equity)}</td>
                          <td>{cand.equityDiff > -0.0005 ? '0.000' : cand.equityDiff.toFixed(3)}</td>
                          <td>{formatPct(cand.winProb)}</td>
                          <td>{formatPct(cand.gammonProb)}</td>
                          <td>{formatPct(cand.loseGammonProb)}</td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              ) : (
                <div className="solution-locked-box">
                  <p>
                    The correct move and top candidate rankings are hidden so you can find a better play yourself.
                  </p>
                  <button
                    type="button"
                    className="btn"
                    onClick={onToggleShowCorrectMove}
                  >
                    Show Correct Move
                  </button>
                </div>
              )}
            </div>
          ) : null}
        </div>
      ) : null}
    </section>
  );
};
