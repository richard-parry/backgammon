import React, { useEffect, useRef, useState } from 'react';
import {
  GameState,
  GeminiModelId,
  KeyMoment,
  MatchStudyReportResponse,
  Player,
  StudyChatMessage,
} from '../types/game';

interface MatchStudyReportModalProps {
  open: boolean;
  game: GameState;
  report: MatchStudyReportResponse | null;
  loading: boolean;
  error: string | null;
  selectedModel: GeminiModelId;
  selectedPlayer: Player;
  onChangeModel: (model: GeminiModelId) => void;
  onChangePlayer: (player: Player) => void;
  onGenerate: (overrides?: { model?: GeminiModelId; player?: Player }) => void;
  onClose: () => void;
  onInspectMoment: (moment: KeyMoment, view: 'original' | 'played' | 'best') => void;
  onAskFollowUp: (question: string) => void;
  chatMessages: StudyChatMessage[];
  chatLoading: boolean;
  chatError: string | null;
}

type StudyTab = 'overview' | 'moments' | 'plan' | 'coach';

const QUICK_PROMPTS = [
  'What is my single biggest leak from this match?',
  'Explain my worst blunder in simple terms.',
  'How should I practice to cut my PR in half?',
];

function formatModelLabel(model: string): string {
  if (model === 'gemini-4-neon') return 'Gemini 4 Neon';
  if (model === 'gemini-4-hydrogen') return 'Gemini 4 Hydrogen';
  if (model === 'gemini-4-carbon') return 'Gemini 4 Carbon';
  return 'Local GNUbg Fallback';
}

function buildMarkdownReport(report: MatchStudyReportResponse): string {
  const lines: string[] = [];
  lines.push(`# Post-Match Study Report — ${report.analyzedPlayer} vs ${report.opponentName}`);
  lines.push('');
  lines.push(`- **Match:** ${report.matchLength}-pt (${report.whiteScore}–${report.blackScore}) · ${report.matchFinished ? 'Finished' : 'In Progress'}`);
  lines.push(`- **Provider:** ${report.provider === 'gemini' ? formatModelLabel(report.model) : 'Local GNU Backgammon Fallback'}`);
  lines.push(`- **Estimated PR:** ${report.stats.estimatedPr.toFixed(1)} (${report.stats.skillTier})`);
  lines.push(`- **Turns Analyzed:** ${report.stats.totalTurnsAnalyzed} | **Best Moves:** ${report.stats.bestMoveCount} | **Blunders:** ${report.stats.blunderCount + report.stats.hugeBlunderCount} | **Avg Loss:** ${report.stats.averageEquityLoss.toFixed(4)}`);
  lines.push('');
  lines.push(`## ${report.headline}`);
  lines.push('');
  lines.push(report.executiveSummary);
  lines.push('');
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
    lines.push('| Type | Turns | Total Loss | Avg Loss | Blunders |');
    lines.push('|---|---:|---:|---:|---:|');
    for (const p of report.positionTypeBreakdown) {
      lines.push(`| ${p.label} | ${p.turnCount} | ${p.totalEquityLoss.toFixed(4)} | ${p.avgEquityLoss.toFixed(4)} | ${p.blunderCount} |`);
    }
    lines.push('');
  }
  if (report.keyMoments.length > 0) {
    lines.push('## Key Moments');
    for (const m of report.keyMoments) {
      lines.push(`### Game ${m.gameNumber}, Turn ${m.turnNumber} — Roll ${m.dice.join('-')} (${m.conceptTag})`);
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

export const MatchStudyReportModal: React.FC<MatchStudyReportModalProps> = ({
  open,
  game,
  report,
  loading,
  error,
  selectedModel,
  selectedPlayer,
  onChangeModel,
  onChangePlayer,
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
  const chatEndRef = useRef<HTMLDivElement | null>(null);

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
    if (activeTab === 'coach') {
      chatEndRef.current?.scrollIntoView({ behavior: 'smooth' });
    }
  }, [activeTab, chatMessages, chatLoading]);

  if (!open) {
    return null;
  }

  const handleDownloadMarkdown = () => {
    if (!report) return;
    const content = buildMarkdownReport(report);
    const blob = new Blob([content], { type: 'text/markdown;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `study-report-${report.gameId.slice(0, 8)}-${report.analyzedPlayer.toLowerCase()}.md`;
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

  const canAskCoach = Boolean(report && report.provider === 'gemini' && report.interactionId);
  const bestPct = report && report.stats.totalTurnsAnalyzed > 0
    ? Math.round((100 * report.stats.bestMoveCount) / report.stats.totalTurnsAnalyzed)
    : 0;
  const totalBlunders = report
    ? report.stats.blunderCount + report.stats.hugeBlunderCount
    : 0;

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
              <h2 id="study-report-title">Post-Match Study Report</h2>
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
              Full-match GNU Backgammon evaluation paired with Gemini 4 coaching insights.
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
              onClick={() => onGenerate({ model: selectedModel, player: selectedPlayer })}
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

        {loading ? (
          <div className="study-loading-box">
            <span className="analysis-spinner" aria-hidden="true" />
            <div>
              <strong>Building your Post-Match Study Report…</strong>
              <p>
                Evaluating confirmed turns with GNU Backgammon and generating structured coaching via{' '}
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
              onClick={() => onGenerate({ model: selectedModel, player: selectedPlayer })}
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
                <span className="stat-label">Avg Equity Loss</span>
                <span className="study-stat-num">{report.stats.averageEquityLoss.toFixed(4)}</span>
              </div>
              <div className="study-stat-tile">
                <span className="stat-label">Generated In</span>
                <span className="study-stat-num">{(report.durationMs / 1000).toFixed(1)}s</span>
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
                      key={`${moment.gameNumber}-${moment.turnNumber}`}
                      className="study-moment-card"
                    >
                      <div className="study-moment-header">
                        <div className="study-moment-meta">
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
                        {QUICK_PROMPTS.map((prompt) => (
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
                            Ask any follow-up question about your match, a specific blunder, or how
                            to approach similar positions next time.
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
                          placeholder="Ask your Gemini coach about this match…"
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
              <strong>Ready to review your match.</strong>
              <p>Click Generate to evaluate all confirmed turns with GNU Backgammon and Gemini.</p>
            </div>
          </div>
        )}
      </div>
    </div>
  );
};
