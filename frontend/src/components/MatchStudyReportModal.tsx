import React, { useEffect, useRef, useState } from 'react';
import {
  GameState,
  GeminiModelId,
  KeyMoment,
  MatchStudyReportResponse,
  MatchTimelinePoint,
  Player,
  STUDY_COUNT_OPTIONS,
  STUDY_DATE_OPTIONS,
  StudyChatMessage,
  StudyScopePreset,
} from '../types/game';

interface MatchStudyReportModalProps {
  open: boolean;
  game: GameState;
  report: MatchStudyReportResponse | null;
  loading: boolean;
  error: string | null;
  selectedModel: GeminiModelId;
  selectedPlayer: Player;
  selectedScope: StudyScopePreset;
  selectedFromDate: string;
  onChangeModel: (model: GeminiModelId) => void;
  onChangePlayer: (player: Player) => void;
  onChangeScope: (scope: StudyScopePreset) => void;
  onChangeFromDate: (date: string) => void;
  onGenerate: (overrides?: {
    model?: GeminiModelId;
    player?: Player;
    scope?: StudyScopePreset;
    fromDate?: string;
  }) => void;
  onClose: () => void;
  onInspectMoment: (moment: KeyMoment, view: 'original' | 'played' | 'best') => void;
  onAskFollowUp: (question: string) => void;
  chatMessages: StudyChatMessage[];
  chatLoading: boolean;
  chatError: string | null;
}

type StudyTab = 'trends' | 'overview' | 'moments' | 'plan' | 'coach';

const SINGLE_QUICK_PROMPTS = [
  'What is my single biggest leak from this match?',
  'Explain my worst blunder in simple terms.',
  'How should I practice to cut my PR in half?',
];

const MULTI_QUICK_PROMPTS = [
  'Why am I slipping in my worsening areas?',
  'What improved most across these matches?',
  'Give me a weekly practice plan from these trends.',
];

function formatModelLabel(model: string): string {
  if (model === 'gemini-4-neon') return 'Gemini 4 Neon';
  if (model === 'gemini-4-hydrogen') return 'Gemini 4 Hydrogen';
  if (model === 'gemini-4-carbon') return 'Gemini 4 Carbon';
  return 'Local GNUbg Fallback';
}

function formatShortDate(iso: string): string {
  if (!iso) return '';
  return iso.length >= 10 ? iso.substring(0, 10) : iso;
}

function trendPillClass(direction?: string | null): string {
  switch ((direction ?? '').toUpperCase()) {
    case 'IMPROVING':
      return 'trend-pill trend-pill-up';
    case 'WORSENING':
    case 'DECLINING':
      return 'trend-pill trend-pill-down';
    default:
      return 'trend-pill trend-pill-flat';
  }
}

function trendPillLabel(direction?: string | null): string {
  switch ((direction ?? '').toUpperCase()) {
    case 'IMPROVING':
      return '↓ Improving';
    case 'WORSENING':
      return '↑ Worsening';
    case 'DECLINING':
      return '↑ Declining';
    case 'STABLE':
      return '→ Steady';
    default:
      return 'Baseline';
  }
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
  lines.push(`- **Matches:** ${report.matchesAnalyzed} (W: ${report.matchesWon}, L: ${report.matchesLost}, In Progress: ${report.matchesInProgress})`);
  lines.push(`- **Provider:** ${report.provider === 'gemini' ? formatModelLabel(report.model) : 'Local GNU Backgammon Fallback'}`);
  lines.push(`- **Estimated PR:** ${report.stats.estimatedPr.toFixed(1)} (${report.stats.skillTier})`);
  lines.push(`- **Turns Analyzed:** ${report.stats.totalTurnsAnalyzed} | **Best Moves:** ${report.stats.bestMoveCount} | **Blunders:** ${report.stats.blunderCount + report.stats.hugeBlunderCount} | **Avg Loss:** ${report.stats.averageEquityLoss.toFixed(4)}`);
  lines.push('');
  lines.push(`## ${report.headline}`);
  lines.push('');
  lines.push(report.executiveSummary);
  lines.push('');
  if (isMulti && report.trends) {
    lines.push('## Trends (Earlier Half vs Recent Half)');
    lines.push(`- **Overall Trajectory:** ${report.trends.overallDirection} (PR ${report.trends.earlierPr.toFixed(1)} → ${report.trends.recentPr.toFixed(1)}, ${report.trends.prDelta >= 0 ? '+' : ''}${report.trends.prDelta.toFixed(1)})`);
    lines.push(`- **Blunder Rate:** ${report.trends.earlierBlunderRatePct.toFixed(1)}% → ${report.trends.recentBlunderRatePct.toFixed(1)}%`);
    lines.push(`- **Best Move Rate:** ${report.trends.earlierBestMoveRatePct.toFixed(1)}% → ${report.trends.recentBestMoveRatePct.toFixed(1)}%`);
    lines.push('');
    lines.push(report.trends.trendSummary);
    lines.push('');
    if (report.trends.improvingHighlights.length > 0) {
      lines.push('### Getting Better');
      for (const h of report.trends.improvingHighlights) {
        lines.push(`- **${h.area}:** ${h.summary} (${h.evidence})`);
      }
      lines.push('');
    }
    if (report.trends.worseningAlerts.length > 0) {
      lines.push('### Getting Worse');
      for (const h of report.trends.worseningAlerts) {
        lines.push(`- **${h.area}:** ${h.summary} (${h.evidence}) — *Action:* ${h.action}`);
      }
      lines.push('');
    }
  }
  if (report.matchTimeline.length > 1) {
    lines.push('## Match Timeline');
    lines.push('| Date | Match | Opponent | Score | Result | Turns | PR | Blunders |');
    lines.push('|---|---|---|---|---|---:|---:|---:|');
    for (const m of report.matchTimeline) {
      const res = m.playerWon === null ? 'In Prog' : m.playerWon ? 'WIN' : 'LOSS';
      lines.push(`| ${formatShortDate(m.playedAt)} | ${m.shortId} | ${m.opponentName} | ${m.whiteScore}-${m.blackScore} | ${res} | ${m.turnsAnalyzed} | ${m.estimatedPr.toFixed(1)} | ${m.blunderCount} |`);
    }
    lines.push('');
  }
  if (report.strengths.length > 0) {
    lines.push('## Strengths');
    for (const s of report.strengths) {
      lines.push(`- ${s}`);
    }
    lines.push('');
  }
  if (report.recurringLeaks.length > 0) {
    lines.push('## Recurring Leaks');
    for (const leak of report.recurringLeaks) {
      lines.push(`### [${leak.severity}] ${leak.title} (${leak.category})`);
      lines.push(`- **Evidence:** ${leak.evidence}`);
      lines.push(`- **Fix:** ${leak.fix}`);
      lines.push('');
    }
  }
  if (report.positionTypeBreakdown.length > 0) {
    lines.push('## Position-Type Breakdown');
    lines.push('| Type | Turns | Total Loss | Avg Loss | Blunders | Trend |');
    lines.push('|---|---:|---:|---:|---:|---|');
    for (const p of report.positionTypeBreakdown) {
      lines.push(`| ${p.label} | ${p.turnCount} | ${p.totalEquityLoss.toFixed(4)} | ${p.avgEquityLoss.toFixed(4)} | ${p.blunderCount} | ${p.trendDirection ?? '-'} |`);
    }
    lines.push('');
  }
  if (report.keyMoments.length > 0) {
    lines.push('## Key Moments');
    for (const m of report.keyMoments) {
      const datePrefix = m.matchDate ? `[${m.matchDate}] ` : '';
      lines.push(`### ${datePrefix}Game ${m.gameNumber}, Turn ${m.turnNumber} — Roll ${m.dice.join('-')} (${m.conceptTag})`);
      lines.push(`- **Played:** \`${m.playedNotation}\` | **Best:** \`${m.bestNotation}\` | **Equity Loss:** -${m.equityLoss.toFixed(3)}`);
      if (m.notableDeltas.length > 0) {
        lines.push(`- **Deltas:** ${m.notableDeltas.join('; ')}`);
      }
      lines.push(`- **Takeaway:** ${m.coachTakeaway}`);
      lines.push('');
    }
  }
  if (report.cubeFeedback) {
    lines.push('## Doubling Cube Feedback');
    lines.push(report.cubeFeedback);
    lines.push('');
  }
  if (report.studyPlan.length > 0) {
    lines.push('## Study Plan');
    for (const d of report.studyPlan) {
      lines.push(`### ${d.title} (${d.focusArea})`);
      lines.push(`${d.drillDescription}`);
      lines.push(`- **Goal:** ${d.goal}`);
      lines.push('');
    }
  }
  if (report.nextMatchFocus) {
    lines.push('## Next Match Focus');
    lines.push(report.nextMatchFocus);
    lines.push('');
  }
  return lines.join('\n');
}

function severityBadgeClass(severity: string): string {
  switch (severity.toUpperCase()) {
    case 'HIGH':
      return 'study-sev-badge sev-high';
    case 'MEDIUM':
      return 'study-sev-badge sev-medium';
    default:
      return 'study-sev-badge sev-low';
  }
}

const PrTrendChart: React.FC<{ points: MatchTimelinePoint[]; avgPr: number }> = ({
  points,
  avgPr,
}) => {
  if (points.length < 2) {
    return null;
  }
  const width = 640;
  const height = 165;
  const padLeft = 40;
  const padRight = 18;
  const padTop = 18;
  const padBottom = 26;
  const plotW = width - padLeft - padRight;
  const plotH = height - padTop - padBottom;

  const prValues = points.map((p) => p.estimatedPr);
  const maxVal = Math.max(...prValues, avgPr, 10) * 1.15;
  const minVal = 0;
  const range = Math.max(1, maxVal - minVal);

  const toX = (idx: number) =>
    padLeft + (points.length === 1 ? plotW / 2 : (idx / (points.length - 1)) * plotW);
  const toY = (val: number) => padTop + plotH - ((val - minVal) / range) * plotH;

  const pathD = points
    .map((p, i) => `${i === 0 ? 'M' : 'L'} ${toX(i).toFixed(1)} ${toY(p.estimatedPr).toFixed(1)}`)
    .join(' ');
  const avgY = toY(avgPr);

  return (
    <div className="study-chart-card">
      <div className="study-chart-header">
        <h4>PR Over Time</h4>
        <span className="study-muted-text">Lower PR is better · Dashed line = range avg ({avgPr.toFixed(1)})</span>
      </div>
      <svg
        viewBox={`0 0 ${width} ${height}`}
        className="study-pr-chart"
        role="img"
        aria-label="Estimated PR trend across matches"
      >
        <line x1={padLeft} y1={padTop} x2={padLeft} y2={padTop + plotH} stroke="#574c42" strokeWidth="1" />
        <line x1={padLeft} y1={padTop + plotH} x2={width - padRight} y2={padTop + plotH} stroke="#574c42" strokeWidth="1" />
        <line
          x1={padLeft}
          y1={avgY}
          x2={width - padRight}
          y2={avgY}
          stroke="#f0b429"
          strokeWidth="1.2"
          strokeDasharray="5 4"
          opacity="0.7"
        />
        <text x={padLeft - 6} y={padTop + 4} textAnchor="end" fontSize="10" fill="#b8aea2">
          {maxVal.toFixed(0)}
        </text>
        <text x={padLeft - 6} y={padTop + plotH + 3} textAnchor="end" fontSize="10" fill="#b8aea2">
          0
        </text>
        <text x={padLeft} y={height - 6} textAnchor="start" fontSize="10" fill="#b8aea2">
          {formatShortDate(points[0].playedAt)}
        </text>
        <text x={width - padRight} y={height - 6} textAnchor="end" fontSize="10" fill="#b8aea2">
          {formatShortDate(points[points.length - 1].playedAt)}
        </text>
        <path d={pathD} fill="none" stroke="#38bdf8" strokeWidth="2.4" strokeLinejoin="round" strokeLinecap="round" />
        {points.map((p, i) => {
          const cx = toX(i);
          const cy = toY(p.estimatedPr);
          const dotColor = p.playerWon === true ? '#86efac' : p.playerWon === false ? '#fca5a5' : '#fcd34d';
          return (
            <circle key={p.matchId} cx={cx} cy={cy} r={points.length > 200 ? 1.8 : points.length > 35 ? 2.5 : 4.2} fill={dotColor} stroke="#1a1613" strokeWidth="1.2">
              <title>
                {`${formatShortDate(p.playedAt)} [${p.shortId}] vs ${p.opponentName} · PR ${p.estimatedPr.toFixed(1)} · ${p.blunderCount} blunders (${p.turnsAnalyzed} turns)`}
              </title>
            </circle>
          );
        })}
      </svg>
    </div>
  );
};

export const MatchStudyReportModal: React.FC<MatchStudyReportModalProps> = ({
  open,
  game,
  report,
  loading,
  error,
  selectedModel,
  selectedPlayer,
  selectedScope,
  selectedFromDate,
  onChangeModel,
  onChangePlayer,
  onChangeScope,
  onChangeFromDate,
  onGenerate,
  onClose,
  onInspectMoment,
  onAskFollowUp,
  chatMessages,
  chatLoading,
  chatError,
}) => {
  const [activeTab, setActiveTab] = useState<StudyTab>('overview');
  const [question, setQuestion] = useState('');
  const [showAllHistory, setShowAllHistory] = useState(false);
  const chatEndRef = useRef<HTMLDivElement | null>(null);
  const lastReportKeyRef = useRef<string | null>(null);

  useEffect(() => {
    if (!open) return;
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape' && !loading) {
        onClose();
      }
    };
    document.addEventListener('keydown', handleKeyDown);
    return () => document.removeEventListener('keydown', handleKeyDown);
  }, [open, loading, onClose]);

  useEffect(() => {
    if (!report) return;
    const key = `${report.gameId}:${report.scope}:${report.matchesAnalyzed}:${report.durationMs}`;
    if (lastReportKeyRef.current !== key) {
      lastReportKeyRef.current = key;
      setActiveTab(report.matchesAnalyzed >= 2 ? 'trends' : 'overview');
      setShowAllHistory(false);
    }
  }, [report]);

  useEffect(() => {
    if (activeTab === 'coach') {
      chatEndRef.current?.scrollIntoView({ behavior: 'smooth' });
    }
  }, [activeTab, chatMessages, chatLoading]);

  if (!open) {
    return null;
  }

  const handleSelectScope = (scope: StudyScopePreset) => {
    onChangeScope(scope);
    if (scope !== 'FROM_DATE' || selectedFromDate) {
      onGenerate({ scope, model: selectedModel, player: selectedPlayer, fromDate: selectedFromDate });
    }
  };

  const handleDownloadMarkdown = () => {
    if (!report) return;
    const content = buildMarkdownReport(report);
    const blob = new Blob([content], { type: 'text/markdown;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    const scopeSlug = report.scope.toLowerCase();
    link.download = `study-report-${scopeSlug}-${report.analyzedPlayer.toLowerCase()}.md`;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
  };

  const handleSubmitQuestion = (event: React.FormEvent) => {
    event.preventDefault();
    const trimmed = question.trim();
    if (!trimmed || chatLoading) return;
    onAskFollowUp(trimmed);
    setQuestion('');
  };

  const isMulti = Boolean(report && report.matchesAnalyzed > 1);
  const canAskCoach = Boolean(report && report.provider === 'gemini' && report.interactionId);
  const bestPct = report && report.stats.totalTurnsAnalyzed > 0
    ? Math.round((100 * report.stats.bestMoveCount) / report.stats.totalTurnsAnalyzed)
    : 0;
  const totalBlunders = report
    ? report.stats.blunderCount + report.stats.hugeBlunderCount
    : 0;
  const quickPrompts = isMulti ? MULTI_QUICK_PROMPTS : SINGLE_QUICK_PROMPTS;

  return (
    <div
      className="modal-backdrop study-modal-backdrop"
      role="dialog"
      aria-modal="true"
      aria-labelledby="study-report-title"
      onClick={(e) => {
        if (e.target === e.currentTarget && !loading) {
          onClose();
        }
      }}
    >
      <div className="modal-card study-modal-card">
        <div className="study-header">
          <div className="study-header-left">
            <div className="study-title-row">
              <h2 id="study-report-title">Study Report &amp; Match Trends</h2>
              {report ? (
                <span
                  className={`study-provider-badge ${report.provider === 'gemini' ? 'provider-gemini' : 'provider-local'}`}
                >
                  {report.provider === 'gemini'
                    ? formatModelLabel(report.model)
                    : 'Local GNUbg Fallback'}
                </span>
              ) : null}
            </div>
            <p className="modal-subtitle">
              Cumulative GNU Backgammon analysis &amp; Gemini 4 coaching — spot what&apos;s improving and what&apos;s slipping.
            </p>
          </div>

          <div className="study-header-controls">
            <div className="segmented-control" role="group" aria-label="Gemini model">
              <button
                type="button"
                className={`segmented-btn ${selectedModel === 'gemini-4-hydrogen' ? 'segmented-btn-active' : ''}`}
                onClick={() => onChangeModel('gemini-4-hydrogen')}
                disabled={loading}
                title="Fast analysis with Gemini 4 Hydrogen"
              >
                Fast · Hydrogen
              </button>
              <button
                type="button"
                className={`segmented-btn ${selectedModel === 'gemini-4-neon' ? 'segmented-btn-active' : ''}`}
                onClick={() => onChangeModel('gemini-4-neon')}
                disabled={loading}
                title="Deep coaching analysis with Gemini 4 Neon"
              >
                Deep · Neon
              </button>
            </div>

            {game.gameMode === 'TWO_PLAYER' ? (
              <div className="segmented-control" role="group" aria-label="Analyzed player">
                <button
                  type="button"
                  className={`segmented-btn ${selectedPlayer === 'WHITE' ? 'segmented-btn-active' : ''}`}
                  onClick={() => onChangePlayer('WHITE')}
                  disabled={loading}
                >
                  White
                </button>
                <button
                  type="button"
                  className={`segmented-btn ${selectedPlayer === 'BLACK' ? 'segmented-btn-active' : ''}`}
                  onClick={() => onChangePlayer('BLACK')}
                  disabled={loading}
                >
                  Black
                </button>
              </div>
            ) : null}

            <button
              type="button"
              className="btn"
              onClick={() => onGenerate({ model: selectedModel, player: selectedPlayer, scope: selectedScope, fromDate: selectedFromDate })}
              disabled={loading}
            >
              {report ? 'Regenerate' : 'Generate'}
            </button>
            <button
              type="button"
              className="btn"
              onClick={handleDownloadMarkdown}
              disabled={!report || loading}
            >
              Download .md
            </button>
            <button
              type="button"
              className="btn"
              onClick={onClose}
              disabled={loading}
            >
              Close
            </button>
          </div>
        </div>

        {/* Multi-Match Range Selector Bar */}
        <div className="study-scope-bar" role="region" aria-label="Study report match range">
          <div className="study-scope-group">
            <span className="study-scope-label">Matches:</span>
            <div className="study-scope-pills" role="group" aria-label="Match count range">
              {STUDY_COUNT_OPTIONS.map((opt) => (
                <button
                  key={opt.value}
                  type="button"
                  className={`preview-btn ${selectedScope === opt.value ? 'preview-btn-active' : ''}`}
                  onClick={() => handleSelectScope(opt.value)}
                  disabled={loading}
                >
                  {opt.label}
                </button>
              ))}
            </div>
          </div>

          <div className="study-scope-group">
            <span className="study-scope-label">Period:</span>
            <div className="study-scope-pills" role="group" aria-label="Date range">
              {STUDY_DATE_OPTIONS.map((opt) => (
                <button
                  key={opt.value}
                  type="button"
                  className={`preview-btn ${selectedScope === opt.value ? 'preview-btn-active' : ''}`}
                  onClick={() => handleSelectScope(opt.value)}
                  disabled={loading}
                >
                  {opt.label}
                </button>
              ))}
              {selectedScope === 'FROM_DATE' ? (
                <div className="study-date-picker-wrap">
                  <input
                    type="date"
                    className="study-date-input"
                    value={selectedFromDate}
                    onChange={(e) => onChangeFromDate(e.target.value)}
                    disabled={loading}
                    aria-label="Start date for match history"
                  />
                  <button
                    type="button"
                    className="preview-btn preview-btn-active"
                    disabled={loading || !selectedFromDate}
                    onClick={() =>
                      onGenerate({
                        scope: 'FROM_DATE',
                        fromDate: selectedFromDate,
                        model: selectedModel,
                        player: selectedPlayer,
                      })
                    }
                  >
                    Apply
                  </button>
                </div>
              ) : null}
            </div>
          </div>
        </div>

        {loading ? (
          <div className="study-loading-box">
            <span className="analysis-spinner" aria-hidden="true" />
            <div>
              <strong>Building your Study Report…</strong>
              <p>
                Evaluating matches with GNU Backgammon (cached per match for speed) and analyzing trends via{' '}
                {formatModelLabel(selectedModel)}.
              </p>
            </div>
          </div>
        ) : error ? (
          <div className="analysis-error" role="alert">
            <span>{error}</span>
            <button
              type="button"
              className="btn error-action-btn"
              onClick={() => onGenerate({ model: selectedModel, player: selectedPlayer, scope: selectedScope, fromDate: selectedFromDate })}
            >
              Retry
            </button>
          </div>
        ) : report ? (
          <div className="study-content">
            {report.fallbackNotice ? (
              <div className="study-fallback-banner" role="status">
                <strong>Offline / Fallback Mode:</strong> {report.fallbackNotice}
              </div>
            ) : null}

            <div className="study-stats-strip">
              <div className="study-stat-tile study-stat-pr">
                <span className="stat-label">Estimated PR</span>
                <span className="study-pr-val">{report.stats.estimatedPr.toFixed(1)}</span>
                <span className="study-tier-label">{report.stats.skillTier}</span>
                {isMulti && report.trends ? (
                  <span className={trendPillClass(report.trends.overallDirection)}>
                    {report.trends.prDelta <= 0 ? '↓ ' : '↑ '}
                    {Math.abs(report.trends.prDelta).toFixed(1)} pts
                  </span>
                ) : null}
              </div>
              <div className="study-stat-tile">
                <span className="stat-label">Matches</span>
                <span className="study-stat-num">{report.matchesAnalyzed}</span>
                {isMulti ? (
                  <span className="study-sub-meta">
                    {report.matchesWon}W–{report.matchesLost}L
                  </span>
                ) : null}
              </div>
              <div className="study-stat-tile">
                <span className="stat-label">Turns Analyzed</span>
                <span className="study-stat-num">{report.stats.totalTurnsAnalyzed}</span>
              </div>
              <div className="study-stat-tile">
                <span className="stat-label">Best Moves</span>
                <span className="study-stat-num study-num-good">
                  {report.stats.bestMoveCount} <small>({bestPct}%)</small>
                </span>
              </div>
              <div className="study-stat-tile">
                <span className="stat-label">Blunders</span>
                <span className={`study-stat-num ${totalBlunders > 0 ? 'stat-danger' : ''}`}>
                  {totalBlunders}
                </span>
              </div>
              <div className="study-stat-tile">
                <span className="stat-label">Avg Eq Loss</span>
                <span className="study-stat-num">{report.stats.averageEquityLoss.toFixed(4)}</span>
              </div>
            </div>

            <div className="study-summary-box">
              <h3 className="study-headline">{report.headline}</h3>
              <p className="study-exec-summary">{report.executiveSummary}</p>
              {report.nextMatchFocus ? (
                <div className="study-next-focus">
                  <strong>Next Match Focus:</strong> {report.nextMatchFocus}
                </div>
              ) : null}
            </div>

            <div className="analysis-tabs study-tabs" role="tablist" aria-label="Study report sections">
              <button
                type="button"
                role="tab"
                aria-selected={activeTab === 'trends'}
                className={`analysis-tab ${activeTab === 'trends' ? 'analysis-tab-active' : ''}`}
                onClick={() => setActiveTab('trends')}
              >
                Trends{isMulti ? ` (${report.matchesAnalyzed})` : ''}
              </button>
              <button
                type="button"
                role="tab"
                aria-selected={activeTab === 'overview'}
                className={`analysis-tab ${activeTab === 'overview' ? 'analysis-tab-active' : ''}`}
                onClick={() => setActiveTab('overview')}
              >
                Overview &amp; Leaks
              </button>
              <button
                type="button"
                role="tab"
                aria-selected={activeTab === 'moments'}
                className={`analysis-tab ${activeTab === 'moments' ? 'analysis-tab-active' : ''}`}
                onClick={() => setActiveTab('moments')}
              >
                Key Moments ({report.keyMoments.length})
              </button>
              <button
                type="button"
                role="tab"
                aria-selected={activeTab === 'plan'}
                className={`analysis-tab ${activeTab === 'plan' ? 'analysis-tab-active' : ''}`}
                onClick={() => setActiveTab('plan')}
              >
                Study Plan ({report.studyPlan.length})
              </button>
              <button
                type="button"
                role="tab"
                aria-selected={activeTab === 'coach'}
                className={`analysis-tab ${activeTab === 'coach' ? 'analysis-tab-active' : ''}`}
                onClick={() => setActiveTab('coach')}
              >
                Ask Coach
              </button>
            </div>

            <div className="study-tab-panel">
              {activeTab === 'trends' ? (
                <div className="study-trends-tab">
                  <div className="study-trend-banner">
                    <div className="study-trend-banner-top">
                      <span className={trendPillClass(report.trends.overallDirection)}>
                        {trendPillLabel(report.trends.overallDirection)}
                      </span>
                      {isMulti ? (
                        <div className="study-trend-metrics">
                          <span className="meta-pill">
                            PR: {report.trends.earlierPr.toFixed(1)} → {report.trends.recentPr.toFixed(1)} ({report.trends.prDelta >= 0 ? '+' : ''}{report.trends.prDelta.toFixed(1)})
                          </span>
                          <span className="meta-pill">
                            Blunder Rate: {report.trends.earlierBlunderRatePct.toFixed(1)}% → {report.trends.recentBlunderRatePct.toFixed(1)}%
                          </span>
                          <span className="meta-pill">
                            Best Moves: {report.trends.earlierBestMoveRatePct.toFixed(1)}% → {report.trends.recentBestMoveRatePct.toFixed(1)}%
                          </span>
                        </div>
                      ) : null}
                    </div>
                    <p className="study-trend-summary-text">{report.trends.trendSummary}</p>
                  </div>

                  {isMulti ? (
                    <>
                      <div className="study-trend-columns">
                        <div className="study-trend-col">
                          <h4 className="trend-heading-up">Getting Better</h4>
                          {report.trends.improvingHighlights.length > 0 ? (
                            report.trends.improvingHighlights.map((item, idx) => (
                              <div key={idx} className="study-trend-card study-trend-card-up">
                                <div className="study-trend-card-title">{item.area}</div>
                                <p className="study-leak-text">{item.summary}</p>
                                <div className="study-trend-evidence">{item.evidence}</div>
                              </div>
                            ))
                          ) : (
                            <p className="study-muted-text">
                              No area showed a strong upward jump between the earlier and recent halves yet.
                            </p>
                          )}
                        </div>

                        <div className="study-trend-col">
                          <h4 className="trend-heading-down">Getting Worse</h4>
                          {report.trends.worseningAlerts.length > 0 ? (
                            report.trends.worseningAlerts.map((item, idx) => (
                              <div key={idx} className="study-trend-card study-trend-card-down">
                                <div className="study-trend-card-title">{item.area}</div>
                                <p className="study-leak-text">{item.summary}</p>
                                <div className="study-trend-evidence">{item.evidence}</div>
                                <p className="study-leak-fix">
                                  <strong>Fix:</strong> {item.action}
                                </p>
                              </div>
                            ))
                          ) : (
                            <p className="study-muted-text">
                              No significant regressions detected between earlier and recent matches.
                            </p>
                          )}
                        </div>
                      </div>

                      <PrTrendChart points={report.matchTimeline} avgPr={report.stats.estimatedPr} />

                      <div className="study-section-card">
                        <h4>Match History ({report.matchTimeline.length})</h4>
                        <div className="study-match-table-wrap">
                          <table className="features-table study-match-table">
                            <thead>
                              <tr>
                                <th>Date</th>
                                <th>Match</th>
                                <th>Opponent</th>
                                <th>Score</th>
                                <th>Result</th>
                                <th>Turns</th>
                                <th>PR</th>
                                <th>Blunders</th>
                              </tr>
                            </thead>
                            <tbody>
                              {(showAllHistory || report.matchTimeline.length <= 100
                                ? [...report.matchTimeline].reverse()
                                : [...report.matchTimeline].reverse().slice(0, 100)
                              ).map((m) => (
                                <tr key={m.matchId}>
                                  <td>{formatShortDate(m.playedAt)}</td>
                                  <td><code>{m.shortId}</code></td>
                                  <td>{m.opponentName}</td>
                                  <td>{m.whiteScore}–{m.blackScore}</td>
                                  <td>
                                    {m.playerWon === null ? (
                                      <span className="meta-pill">In Prog</span>
                                    ) : m.playerWon ? (
                                      <span className="trend-pill trend-pill-up">Win</span>
                                    ) : (
                                      <span className="trend-pill trend-pill-down">Loss</span>
                                    )}
                                  </td>
                                  <td>{m.turnsAnalyzed}</td>
                                  <td><strong>{m.estimatedPr.toFixed(1)}</strong></td>
                                  <td className={m.blunderCount > 0 ? 'stat-danger' : ''}>{m.blunderCount}</td>
                                </tr>
                              ))}
                            </tbody>
                          </table>
                        </div>
                        {report.matchTimeline.length > 100 && !showAllHistory ? (
                          <div style={{ marginTop: '0.6rem', textAlign: 'center' }}>
                            <button
                              type="button"
                              className="preview-btn"
                              onClick={() => setShowAllHistory(true)}
                            >
                              Show all {report.matchTimeline.length} matches
                            </button>
                          </div>
                        ) : null}
                      </div>
                    </>
                  ) : (
                    <div className="study-section-card">
                      <h4>Compare Across Multiple Matches</h4>
                      <p className="study-muted-text" style={{ marginBottom: '0.65rem' }}>
                        Pick a wider range above to unlock your PR-over-time chart and see which position types and tactical habits are getting better or worse.
                      </p>
                      <div className="study-quick-prompts">
                        <button type="button" className="preview-btn" onClick={() => handleSelectScope('LAST_10')}>
                          Previous 10 Matches
                        </button>
                        <button type="button" className="preview-btn" onClick={() => handleSelectScope('LAST_WEEK')}>
                          Last Week
                        </button>
                        <button type="button" className="preview-btn" onClick={() => handleSelectScope('LAST_MONTH')}>
                          Last Month
                        </button>
                      </div>
                    </div>
                  )}
                </div>
              ) : null}

              {activeTab === 'overview' ? (
                <div className="study-overview-grid">
                  <div className="study-section-card">
                    <h4>Strengths</h4>
                    {report.strengths.length > 0 ? (
                      <ul className="study-list">
                        {report.strengths.map((s, idx) => (
                          <li key={idx}>{s}</li>
                        ))}
                      </ul>
                    ) : (
                      <p className="study-muted-text">Play more turns to surface consistent strengths.</p>
                    )}

                    <h4 style={{ marginTop: '1rem' }}>Doubling Cube Feedback</h4>
                    <p className="study-cube-text">{report.cubeFeedback}</p>
                  </div>

                  <div className="study-section-card">
                    <h4>Position-Type Breakdown</h4>
                    <table className="features-table">
                      <thead>
                        <tr>
                          <th>Type</th>
                          <th>Turns</th>
                          <th>Total Loss</th>
                          <th>Avg Loss</th>
                          <th>Blunders</th>
                          {isMulti ? <th>Trend</th> : null}
                        </tr>
                      </thead>
                      <tbody>
                        {report.positionTypeBreakdown.map((p) => (
                          <tr key={p.positionType}>
                            <td>{p.label}</td>
                            <td>{p.turnCount}</td>
                            <td>{p.totalEquityLoss.toFixed(4)}</td>
                            <td>{p.avgEquityLoss.toFixed(4)}</td>
                            <td className={p.blunderCount > 0 ? 'stat-danger' : ''}>{p.blunderCount}</td>
                            {isMulti ? (
                              <td>
                                {p.trendDirection ? (
                                  <span className={trendPillClass(p.trendDirection)}>
                                    {trendPillLabel(p.trendDirection)}
                                  </span>
                                ) : (
                                  <span className="study-muted-text">—</span>
                                )}
                              </td>
                            ) : null}
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>

                  <div className="study-leaks-section">
                    <h4>Recurring Leaks</h4>
                    {report.recurringLeaks.length > 0 ? (
                      <div className="study-leaks-grid">
                        {report.recurringLeaks.map((leak, idx) => (
                          <div key={idx} className="study-leak-card">
                            <div className="study-leak-header">
                              <span className={severityBadgeClass(leak.severity)}>{leak.severity}</span>
                              <span className="meta-pill">{leak.category}</span>
                            </div>
                            <div className="study-leak-title">{leak.title}</div>
                            <p className="study-leak-text">
                              <strong>Evidence:</strong> {leak.evidence}
                            </p>
                            <p className="study-leak-fix">
                              <strong>Fix:</strong> {leak.fix}
                            </p>
                          </div>
                        ))}
                      </div>
                    ) : (
                      <p className="study-muted-text">
                        No major recurring leaks detected in this sample. Keep up the accurate play!
                      </p>
                    )}
                  </div>
                </div>
              ) : null}

              {activeTab === 'moments' ? (
                <div className="study-moments-list">
                  {report.keyMoments.map((moment) => (
                    <div
                      key={`${moment.matchId ?? 'cur'}-${moment.gameNumber}-${moment.turnNumber}`}
                      className="study-moment-card"
                    >
                      <div className="study-moment-header">
                        <div className="study-moment-meta">
                          {isMulti && moment.matchDate ? (
                            <span className="meta-pill">{moment.matchDate}</span>
                          ) : null}
                          {isMulti && moment.matchId ? (
                            <span className="meta-pill">#{moment.matchId.slice(0, 6)}</span>
                          ) : null}
                          <span className="meta-pill">
                            G{moment.gameNumber} · Turn {moment.turnNumber}
                          </span>
                          <span className="meta-pill">Roll {moment.dice.join('-')}</span>
                          <span className="meta-pill meta-pill-type">{moment.conceptTag}</span>
                        </div>
                        <span
                          className={`study-moment-loss ${
                            moment.equityLoss >= 0.08
                              ? 'loss-bad'
                              : moment.equityLoss >= 0.02
                                ? 'loss-mid'
                                : 'loss-good'
                          }`}
                        >
                          {moment.equityLoss < 0.0005 ? '0.000' : `-${moment.equityLoss.toFixed(3)}`}
                        </span>
                      </div>

                      <div className="study-moment-moves">
                        <span>
                          Played: <code>{moment.playedNotation}</code>
                        </span>
                        <span className="study-arrow">→</span>
                        <span>
                          Best: <code className="code-best">{moment.bestNotation}</code>
                        </span>
                        {moment.blunderLabel ? (
                          <span className="meta-pill">{moment.blunderLabel}</span>
                        ) : null}
                      </div>

                      <p className="study-moment-takeaway">{moment.coachTakeaway}</p>

                      {moment.notableDeltas.length > 0 ? (
                        <div className="study-moment-deltas">
                          {moment.notableDeltas.map((d, i) => (
                            <span key={i} className="study-delta-chip">
                              {d}
                            </span>
                          ))}
                        </div>
                      ) : null}

                      <div className="study-moment-actions">
                        <span className="preview-bar-label">Inspect on board:</span>
                        <button
                          type="button"
                          className="preview-btn"
                          onClick={() => onInspectMoment(moment, 'original')}
                        >
                          Before
                        </button>
                        <button
                          type="button"
                          className="preview-btn"
                          onClick={() => onInspectMoment(moment, 'played')}
                        >
                          Played
                        </button>
                        <button
                          type="button"
                          className="preview-btn"
                          onClick={() => onInspectMoment(moment, 'best')}
                        >
                          Best
                        </button>
                      </div>
                    </div>
                  ))}
                </div>
              ) : null}

              {activeTab === 'plan' ? (
                <div className="study-drills-grid">
                  {report.studyPlan.map((drill, idx) => (
                    <div key={idx} className="study-drill-card">
                      <div className="study-drill-header">
                        <span className="study-drill-num">Drill {idx + 1}</span>
                        <span className="meta-pill meta-pill-type">{drill.focusArea}</span>
                      </div>
                      <h4 className="study-drill-title">{drill.title}</h4>
                      <p className="study-drill-desc">{drill.drillDescription}</p>
                      <div className="study-drill-goal">
                        <strong>Goal:</strong> {drill.goal}
                      </div>
                    </div>
                  ))}
                </div>
              ) : null}

              {activeTab === 'coach' ? (
                <div className="study-chat-container">
                  {!canAskCoach ? (
                    <div className="study-fallback-banner">
                      Interactive follow-up Q&amp;A requires a live Gemini API connection. Set{' '}
                      <code>GOOGLE_API_KEY</code> on the backend and regenerate the report.
                    </div>
                  ) : (
                    <>
                      <div className="study-quick-prompts">
                        {quickPrompts.map((prompt) => (
                          <button
                            key={prompt}
                            type="button"
                            className="preview-btn"
                            disabled={chatLoading}
                            onClick={() => onAskFollowUp(prompt)}
                          >
                            {prompt}
                          </button>
                        ))}
                      </div>

                      <div className="study-chat-messages" aria-live="polite">
                        {chatMessages.length === 0 ? (
                          <p className="study-muted-text">
                            Ask any follow-up question about your matches, trends, a specific blunder,
                            or how to approach similar positions next time.
                          </p>
                        ) : (
                          chatMessages.map((msg, idx) => (
                            <div
                              key={idx}
                              className={`study-chat-bubble ${
                                msg.role === 'user' ? 'bubble-user' : 'bubble-coach'
                              }`}
                            >
                              <div className="study-chat-role">
                                {msg.role === 'user'
                                  ? 'You'
                                  : `Coach · ${msg.model ? formatModelLabel(msg.model) : 'Gemini'}`}
                              </div>
                              <div className="study-chat-text">{msg.text}</div>
                            </div>
                          ))
                        )}
                        {chatLoading ? (
                          <div className="study-chat-bubble bubble-coach">
                            <span className="analysis-spinner" aria-hidden="true" /> Thinking…
                          </div>
                        ) : null}
                        <div ref={chatEndRef} />
                      </div>

                      {chatError ? (
                        <div className="analysis-error" role="alert">
                          <span>{chatError}</span>
                        </div>
                      ) : null}

                      <form className="study-chat-form" onSubmit={handleSubmitQuestion}>
                        <input
                          type="text"
                          className="study-chat-input"
                          placeholder="Ask your Gemini coach about these matches and trends…"
                          value={question}
                          onChange={(e) => setQuestion(e.target.value)}
                          disabled={chatLoading}
                        />
                        <button
                          type="submit"
                          className="btn btn-primary"
                          disabled={chatLoading || !question.trim()}
                        >
                          Ask
                        </button>
                      </form>
                    </>
                  )}
                </div>
              ) : null}
            </div>
          </div>
        ) : (
          <div className="study-loading-box">
            <div>
              <strong>Ready to review your matches.</strong>
              <p>Select a match count or date range above and click Generate.</p>
            </div>
          </div>
        )}
      </div>
    </div>
  );
};
