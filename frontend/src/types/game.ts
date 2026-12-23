export type Player = 'WHITE' | 'BLACK';

export type GameStatus =
  | 'WAITING_FOR_ROLL'
  | 'WAITING_FOR_DOUBLE_RESPONSE'
  | 'WAITING_FOR_MOVE'
  | 'WAITING_FOR_CONFIRM'
  | 'GAME_OVER'
  | 'FINISHED';

export type GameMode = 'ONE_PLAYER' | 'TWO_PLAYER';

export type CpuLevel = 'BEGINNER' | 'INTERMEDIATE' | 'ADVANCED' | 'EXPERT';

export type MatchLength = 1 | 3 | 5 | 7;

export const MATCH_LENGTH_OPTIONS: MatchLength[] = [1, 3, 5, 7];

export const BAR_POINT = -1;
export const BEAR_OFF_POINT = 24;

export interface CpuLevelOption {
  value: CpuLevel;
  label: string;
  description: string;
}

export const CPU_LEVEL_OPTIONS: CpuLevelOption[] = [
  {
    value: 'BEGINNER',
    label: 'Beginner',
    description: 'GNU Backgammon neural net with heavy noise for relaxed beginner-friendly play.',
  },
  {
    value: 'INTERMEDIATE',
    label: 'Intermediate',
    description: 'GNU Backgammon neural net with moderate inaccuracies.',
  },
  {
    value: 'ADVANCED',
    label: 'Advanced',
    description: 'Pure 0-ply GNU Backgammon neural net and cube decisions.',
  },
  {
    value: 'EXPERT',
    label: 'Expert',
    description: '1-ply GNU Backgammon neural net lookahead and cube decisions.',
  },
];

export interface MoveOption {
  fromPoint: number;
  toPoint: number;
  dieUsed: number;
}

export interface MoveRequest {
  fromPoint: number;
  toPoint: number;
}

export interface PointMakeOption {
  targetPoint: number;
  moves: MoveOption[];
}

export interface CombinedMoveOption {
  fromPoint: number;
  toPoint: number;
  moves: MoveOption[];
}

export interface ResignOption {
  points: number;
  label: string;
  endsMatch: boolean;
}

export interface ResignRequest {
  points: number;
}

export interface MoveBatchRequest {
  moves: MoveRequest[];
}

export interface CreateGameRequest {
  gameMode: GameMode;
  cpuLevel: CpuLevel;
  matchLength?: MatchLength;
}

export interface GameSettingsRequest {
  gameMode: GameMode;
  cpuLevel: CpuLevel;
  matchLength?: MatchLength;
}

export interface DoubleResponseRequest {
  accept: boolean;
}

export interface GameState {
  id: string;
  points: number[];
  whiteBar: number;
  blackBar: number;
  whiteBorneOff: number;
  blackBorneOff: number;
  currentTurn: Player;
  status: GameStatus;
  dice: number[];
  remainingDice: number[];
  legalMoves: MoveOption[];
  winner: Player | null;
  lastMessage: string;
  gameMode: GameMode;
  cpuLevel: CpuLevel;
  lastCpuStrategy: string | null;
  diceOwner: Player | null;
  matchLength: MatchLength;
  whiteScore: number;
  blackScore: number;
  gameNumber: number;
  cubeValue: number;
  cubeOwner: Player | null;
  doubleOfferedBy: Player | null;
  crawfordGame: boolean;
  canDouble: boolean;
  gameWinner: Player | null;
  pointMakeOptions: PointMakeOption[];
  canUndo: boolean;
  canConfirm: boolean;
  matchStarted: boolean;
  canRedoTurn: boolean;
  combinedMoveOptions?: CombinedMoveOption[];
  resignOptions?: ResignOption[];
}

export type BlunderLevel = 'NONE' | 'MINOR_MISTAKE' | 'MISTAKE' | 'BLUNDER' | 'HUGE_BLUNDER';

export type BlunderThresholdPreset = 0.04 | 0.08 | 0.12;

export const BLUNDER_THRESHOLD_OPTIONS: { value: BlunderThresholdPreset; label: string }[] = [
  { value: 0.04, label: 'Strict (0.04)' },
  { value: 0.08, label: 'Normal (0.08)' },
  { value: 0.12, label: 'Relaxed (0.12)' },
];

export type CoachingMode = 'OFF' | 'ANALYSIS' | 'TRAINING';

export type BoardPreviewMode = 'live' | 'original' | 'played' | 'best' | 'suggested';

export interface BoardPreview {
  points: number[];
  whiteBar: number;
  blackBar: number;
  whiteBorneOff: number;
  blackBorneOff: number;
}

export interface SimpleExplanation {
  race: string;
  board: string;
  threat: string;
}

export interface ExplanationResult {
  summary: string;
  simple: SimpleExplanation;
  reasons: string[];
  coachTip: string;
  bestMoveHint?: string;
  confidence: 'low' | 'medium' | 'high' | string;
  provider: string;
}

export interface FeatureVector {
  positionType: string;
  playerPipCount: number;
  opponentPipCount: number;
  pipDifference: number;
  playerMadePoints: number;
  opponentMadePoints: number;
  playerAnchors: number;
  opponentAnchors: number;
  playerLongestPrime: number;
  opponentLongestPrime: number;
  playerHomeBoardStrength: number;
  opponentHomeBoardStrength: number;
  playerBlotCount: number;
  opponentBlotCount: number;
  playerDirectShots: number;
  playerIndirectShots: number;
  opponentDirectShots: number;
  opponentIndirectShots: number;
  playerMobility: number;
  opponentMobility: number;
  playerBarCheckers: number;
  opponentBarCheckers: number;
  playerEscapedCheckers: number;
  opponentEscapedCheckers: number;
  playerTrappedCheckers: number;
  opponentTrappedCheckers: number;
  playerBorneOff: number;
  opponentBorneOff: number;
  playerWastage: number;
  opponentWastage: number;
}

export interface FeatureDelta {
  feature: string;
  label: string;
  playedValue: number;
  bestValue: number;
  delta: number;
  notable: boolean;
}

export interface FeatureComparison {
  playedFeatures: FeatureVector;
  bestFeatures: FeatureVector;
  deltas: FeatureDelta[];
  notableDeltas: FeatureDelta[];
}

export interface CandidateMoveDto {
  rank: number;
  notation: string;
  moves: MoveOption[];
  equity: number;
  equityDiff: number;
  winProb: number;
  gammonProb: number;
  backgammonProb: number;
  loseProb: number;
  loseGammonProb: number;
  loseBackgammonProb: number;
  isPlayed: boolean;
  resultingBoard: BoardPreview;
}

export interface MoveAnalysisResponse {
  gameId: string;
  gameNumber: number;
  turnNumber: number;
  player: Player;
  dice: number[];
  engine: string;
  plies: number;
  positionClass: string;
  positionType: string;
  playedMove: CandidateMoveDto;
  bestMove: CandidateMoveDto;
  topMoves: CandidateMoveDto[];
  equityLoss: number;
  blunderThreshold: number;
  blunderLevel: BlunderLevel;
  blunderLabel: string;
  isMistake: boolean;
  isBlunder: boolean;
  isBestMove: boolean;
  forcedMove: boolean;
  originalBoard: BoardPreview;
  features: FeatureComparison;
  explanation: ExplanationResult | null;
  durationMs: number;
}

export interface AnalyzeTurnRequest {
  blunderThreshold?: number;
  plies?: number;
  includeExplanation?: boolean;
}

export interface MoveSuggestionResponse {
  gameId: string;
  gameNumber: number;
  player: Player;
  dice: number[];
  remainingDice: number[];
  engine: string;
  plies: number;
  positionClass: string;
  positionType: string;
  bestMove: CandidateMoveDto;
  topMoves: CandidateMoveDto[];
  forcedMove: boolean;
  summary: string;
  reasons: string[];
  hints: string[];
  durationMs: number;
}

export interface DoubleSuggestionResponse {
  gameId: string;
  gameNumber: number;
  responder: Player;
  offeredBy: Player;
  currentCubeValue: number;
  proposedCubeValue: number;
  matchLength: number;
  responderScore: number;
  opponentScore: number;
  engine: string;
  positionClass: string;
  positionType: string;
  recommendedTake: boolean;
  borderline: boolean;
  takeEquity: number;
  passEquity: number;
  cubelessEquity: number;
  winProb: number;
  winGammonProb: number;
  winBackgammonProb: number;
  loseProb: number;
  loseGammonProb: number;
  loseBackgammonProb: number;
  summary: string;
  hints: string[];
  reasons: string[];
  durationMs: number;
}

export type GeminiModelId = 'gemini-4-hydrogen' | 'gemini-4-neon';

export type StudyScopePreset =
  | 'LAST_1'
  | 'LAST_10'
  | 'LAST_50'
  | 'LAST_100'
  | 'ALL'
  | 'LAST_DAY'
  | 'LAST_WEEK'
  | 'LAST_FORTNIGHT'
  | 'LAST_MONTH'
  | 'YEAR_TO_DATE'
  | 'LAST_YEAR'
  | 'FROM_DATE';

export const STUDY_COUNT_OPTIONS: { value: StudyScopePreset; label: string }[] = [
  { value: 'LAST_1', label: 'Last Match' },
  { value: 'LAST_10', label: 'Previous 10' },
  { value: 'LAST_50', label: 'Previous 50' },
  { value: 'LAST_100', label: 'Previous 100' },
  { value: 'ALL', label: 'All' },
];

export const STUDY_DATE_OPTIONS: { value: StudyScopePreset; label: string }[] = [
  { value: 'LAST_DAY', label: 'Last Day' },
  { value: 'LAST_WEEK', label: 'Last Week' },
  { value: 'LAST_FORTNIGHT', label: 'Fortnight' },
  { value: 'LAST_MONTH', label: 'Last Month' },
  { value: 'YEAR_TO_DATE', label: 'Year to Date' },
  { value: 'LAST_YEAR', label: 'Last Year' },
  { value: 'ALL', label: 'All' },
  { value: 'FROM_DATE', label: 'From Date' },
];

export interface StudyReportRequest {
  player?: Player;
  model?: GeminiModelId;
  blunderThreshold?: number;
  scope?: StudyScopePreset;
  fromDate?: string;
}

export interface StudyFollowUpRequest {
  interactionId: string;
  question: string;
  model?: GeminiModelId;
}

export interface StudyFollowUpResponse {
  interactionId: string;
  answer: string;
  model: string;
  provider: string;
}

export interface GeminiStatusResponse {
  configured: boolean;
  defaultModel: string;
  availableModels: string[];
}

export interface PositionTypeStat {
  positionType: string;
  label: string;
  turnCount: number;
  totalEquityLoss: number;
  avgEquityLoss: number;
  blunderCount: number;
  trendDirection?: 'IMPROVING' | 'WORSENING' | 'STABLE' | string | null;
  avgLossDelta?: number | null;
}

export interface MatchTimelinePoint {
  matchId: string;
  shortId: string;
  playedAt: string;
  opponentName: string;
  matchLength: number;
  whiteScore: number;
  blackScore: number;
  matchFinished: boolean;
  winner: Player | null;
  playerWon: boolean | null;
  turnsAnalyzed: number;
  bestMoveCount: number;
  blunderCount: number;
  averageEquityLoss: number;
  estimatedPr: number;
  skillTier: string;
}

export interface AreaTrend {
  areaKey: string;
  label: string;
  areaKind: 'POSITION_TYPE' | 'TACTICAL' | string;
  earlierMetric: number;
  recentMetric: number;
  delta: number;
  earlierSamples: number;
  recentSamples: number;
  direction: 'IMPROVING' | 'WORSENING' | 'STABLE' | string;
  unitLabel: string;
  summary: string;
}

export interface TrendHighlight {
  area: string;
  summary: string;
  evidence: string;
  action: string;
}

export interface MatchTrendAnalysis {
  overallDirection: 'IMPROVING' | 'DECLINING' | 'STABLE' | 'SINGLE_MATCH' | string;
  earlierMatchCount: number;
  recentMatchCount: number;
  earlierTurns: number;
  recentTurns: number;
  earlierPr: number;
  recentPr: number;
  prDelta: number;
  earlierBlunderRatePct: number;
  recentBlunderRatePct: number;
  blunderRateDeltaPct: number;
  earlierBestMoveRatePct: number;
  recentBestMoveRatePct: number;
  bestMoveRateDeltaPct: number;
  improvingAreas: AreaTrend[];
  worseningAreas: AreaTrend[];
  stableAreas: AreaTrend[];
  trendSummary: string;
  improvingHighlights: TrendHighlight[];
  worseningAlerts: TrendHighlight[];
}

export interface KeyMoment {
  matchId?: string | null;
  matchDate?: string | null;
  gameNumber: number;
  turnNumber: number;
  player: Player;
  dice: number[];
  playedNotation: string;
  bestNotation: string;
  equityLoss: number;
  blunderLevel: BlunderLevel;
  blunderLabel: string;
  positionType: string;
  originalBoard: BoardPreview;
  playedBoard: BoardPreview;
  bestBoard: BoardPreview;
  notableDeltas: string[];
  coachTakeaway: string;
  conceptTag: string;
}

export interface RecurringLeak {
  category: string;
  title: string;
  severity: 'HIGH' | 'MEDIUM' | 'LOW' | string;
  evidence: string;
  fix: string;
}

export interface StudyDrill {
  title: string;
  focusArea: string;
  drillDescription: string;
  goal: string;
}

export interface MatchStudySummaryStats {
  totalTurnsAnalyzed: number;
  bestMoveCount: number;
  minorMistakeCount: number;
  mistakeCount: number;
  blunderCount: number;
  hugeBlunderCount: number;
  totalEquityLoss: number;
  averageEquityLoss: number;
  estimatedPr: number;
  skillTier: string;
}

export interface MatchStudyReportResponse {
  gameId: string;
  analyzedPlayer: Player;
  opponentName: string;
  gameMode: GameMode;
  cpuLevel: CpuLevel;
  matchLength: number;
  whiteScore: number;
  blackScore: number;
  matchFinished: boolean;
  winner: Player | null;
  scope: StudyScopePreset;
  scopeLabel: string;
  rangeStart: string;
  rangeEnd: string;
  matchesAnalyzed: number;
  matchesWon: number;
  matchesLost: number;
  matchesInProgress: number;
  provider: string;
  model: string;
  interactionId: string | null;
  fallbackNotice: string | null;
  stats: MatchStudySummaryStats;
  positionTypeBreakdown: PositionTypeStat[];
  trends: MatchTrendAnalysis;
  matchTimeline: MatchTimelinePoint[];
  headline: string;
  executiveSummary: string;
  strengths: string[];
  recurringLeaks: RecurringLeak[];
  keyMoments: KeyMoment[];
  cubeFeedback: string;
  studyPlan: StudyDrill[];
  nextMatchFocus: string;
  matTranscript: string;
  durationMs: number;
}

export interface StudyChatMessage {
  role: 'user' | 'coach';
  text: string;
  model?: string;
}

export type BoardThemeId =
  | 'classic-walnut'
  | 'tournament-emerald'
  | 'midnight-navy'
  | 'royal-burgundy'
  | 'nordic-slate'
  | 'mediterranean-teal'
  | 'espresso-gold'
  | 'royal-amethyst'
  | 'desert-sand'
  | 'forest-olive';

export interface BoardTheme {
  id: BoardThemeId;
  name: string;
  frame: string;
  bar: string;
  barSelected: string;
  trayBorder: string;
  felt: string;
  pointDark: string;
  pointLight: string;
}

export const BOARD_THEMES: BoardTheme[] = [
  {
    id: 'classic-walnut',
    name: 'Classic Walnut',
    frame: '#4a2e1b',
    bar: '#3a2213',
    barSelected: '#52301b',
    trayBorder: '#6b4528',
    felt: '#d9c2a3',
    pointDark: '#8b3a2b',
    pointLight: '#e7d6be',
  },
  {
    id: 'tournament-emerald',
    name: 'Tournament Emerald',
    frame: '#2b1d12',
    bar: '#21160d',
    barSelected: '#3b2718',
    trayBorder: '#4a3220',
    felt: '#1f5c3a',
    pointDark: '#8f2d24',
    pointLight: '#e6dcc6',
  },
  {
    id: 'midnight-navy',
    name: 'Midnight Navy',
    frame: '#172133',
    bar: '#0f1726',
    barSelected: '#23334f',
    trayBorder: '#334766',
    felt: '#1e3a5f',
    pointDark: '#2f5d8a',
    pointLight: '#d8e2ec',
  },
  {
    id: 'royal-burgundy',
    name: 'Royal Burgundy',
    frame: '#3b121c',
    bar: '#2b0c14',
    barSelected: '#541b29',
    trayBorder: '#6b2537',
    felt: '#5c1e2e',
    pointDark: '#2c1820',
    pointLight: '#ead7c5',
  },
  {
    id: 'nordic-slate',
    name: 'Nordic Slate',
    frame: '#252a33',
    bar: '#1b1f26',
    barSelected: '#343b47',
    trayBorder: '#475161',
    felt: '#6b7785',
    pointDark: '#2f3946',
    pointLight: '#e3e8ee',
  },
  {
    id: 'mediterranean-teal',
    name: 'Mediterranean Teal',
    frame: '#16383a',
    bar: '#0f282a',
    barSelected: '#204e51',
    trayBorder: '#2d6468',
    felt: '#1f6468',
    pointDark: '#b55239',
    pointLight: '#efe5d4',
  },
  {
    id: 'espresso-gold',
    name: 'Espresso & Gold',
    frame: '#241913',
    bar: '#19110d',
    barSelected: '#36251c',
    trayBorder: '#695035',
    felt: '#4a382b',
    pointDark: '#7d5d33',
    pointLight: '#ebd9b7',
  },
  {
    id: 'royal-amethyst',
    name: 'Royal Amethyst',
    frame: '#2a1938',
    bar: '#1e1129',
    barSelected: '#3d2452',
    trayBorder: '#543470',
    felt: '#432859',
    pointDark: '#6c3d82',
    pointLight: '#e8def0',
  },
  {
    id: 'desert-sand',
    name: 'Desert Sand',
    frame: '#5c3b24',
    bar: '#472c1a',
    barSelected: '#734a2e',
    trayBorder: '#8a5c3a',
    felt: '#e8d5b5',
    pointDark: '#a84a28',
    pointLight: '#c99e6b',
  },
  {
    id: 'forest-olive',
    name: 'Forest Olive',
    frame: '#2b2e1e',
    bar: '#1f2216',
    barSelected: '#3b402a',
    trayBorder: '#52573c',
    felt: '#536143',
    pointDark: '#7a4b2a',
    pointLight: '#e4e0cc',
  },
];

export type GameWinType = 'SINGLE' | 'GAMMON' | 'BACKGAMMON' | 'DOUBLE_DROP' | 'RESIGN';

export interface MatchSummaryDto {
  id: string;
  userId: string;
  username: string;
  gameMode: GameMode;
  cpuLevel: CpuLevel;
  matchLength: number;
  whiteScore: number;
  blackScore: number;
  currentGameNumber: number;
  status: GameStatus;
  winner: Player | null;
  userWon: boolean | null;
  gamesPlayed: number;
  startedAt: string;
  updatedAt: string;
  completedAt: string | null;
  player1Name: string;
  player2Name: string;
  userPerspective: Player;
  sourceSite: string | null;
  starred: boolean;
  whitePr: number | null;
  blackPr: number | null;
}

export interface MatchHistoryPageDto {
  items: MatchSummaryDto[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  hasMore: boolean;
  availableMatchLengths: number[];
}

export interface CubeActionOption {
  action: string;
  label: string;
  equity: number;
  equityDiff: number;
  isPlayed: boolean;
  isBest: boolean;
}

export interface CubeAnalysisDto {
  cubeAvailable: boolean;
  unavailableReason: string | null;
  currentCubeValue: number;
  proposedCubeValue: number;
  cubeOwner: Player | null;
  crawfordGame: boolean;
  winProb: number;
  winGammonProb: number;
  winBackgammonProb: number;
  loseProb: number;
  loseGammonProb: number;
  loseBackgammonProb: number;
  cubelessEquity: number;
  playedAction: string;
  bestAction: string;
  equityLoss: number;
  blunderLevel: BlunderLevel;
  blunderLabel: string;
  isMistake: boolean;
  isBlunder: boolean;
  options: CubeActionOption[];
}

export interface AnalyzedMoveEntry {
  id: string;
  gameNumber: number;
  turnNumber: number;
  eventIndex: number;
  kind: 'CHECKER' | 'DOUBLE' | 'TAKE' | 'DROP' | string;
  player: Player;
  dice: number[];
  whiteScore: number;
  blackScore: number;
  cubeValue: number;
  cubeOwner: Player | null;
  crawfordGame: boolean;
  boardBefore: BoardPreview;
  whitePipCount: number;
  blackPipCount: number;
  playedNotation: string;
  bestNotation: string;
  equityLoss: number;
  blunderLevel: BlunderLevel;
  blunderLabel: string;
  isBestMove: boolean;
  isMistake: boolean;
  isBlunder: boolean;
  forcedMove: boolean;
  plies: number;
  positionType: string;
  playedMove: CandidateMoveDto | null;
  bestMove: CandidateMoveDto | null;
  topMoves: CandidateMoveDto[];
  cubeAnalysis: CubeAnalysisDto;
  explanation: ExplanationResult | null;
}

export interface AnalyzedGameDto {
  gameNumber: number;
  startWhiteScore: number;
  startBlackScore: number;
  endWhiteScore: number;
  endBlackScore: number;
  winner: Player | null;
  pointsAwarded: number;
  winType: GameWinType | null;
  crawfordGame: boolean;
  moves: AnalyzedMoveEntry[];
}

export interface PlayerMatchStatsDto {
  player: Player;
  name: string;
  elo: string | null;
  pr: number;
  skillTier: string;
  totalCheckerMoves: number;
  bestMoves: number;
  mistakes: number;
  blunders: number;
  totalCheckerLoss: number;
  cubeDecisions: number;
  cubeMistakes: number;
  cubeBlunders: number;
  totalCubeLoss: number;
}

export interface FullMatchAnalysisResponse {
  matchId: string;
  matchLength: number;
  whiteScore: number;
  blackScore: number;
  status: GameStatus;
  winner: Player | null;
  userPerspective: Player;
  sourceSite: string | null;
  playedAt: string;
  starred: boolean;
  plies: number;
  whiteStats: PlayerMatchStatsDto;
  blackStats: PlayerMatchStatsDto;
  games: AnalyzedGameDto[];
  durationMs: number;
}
