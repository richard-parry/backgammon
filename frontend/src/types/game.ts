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
    description: 'Simple pip-and-safety heuristics with frequent inaccuracies and no opening book.',
  },
  {
    value: 'INTERMEDIATE',
    label: 'Intermediate',
    description: 'Uses opening book frequently, classifies the 5 game plans, and evaluates blot-hit odds.',
  },
  {
    value: 'ADVANCED',
    label: 'Advanced',
    description: 'Full opening book, dynamic game-plan selection, and Keith Count race/bear-off tuning.',
  },
  {
    value: 'EXPERT',
    label: 'Expert',
    description: 'Full opening book, all 5 game plans, Keith Count, and 2-ply expectiminimax lookahead.',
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
}
