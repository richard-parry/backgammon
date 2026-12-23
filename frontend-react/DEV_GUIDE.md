# `frontend-react` (React) Developer Guide

Welcome! This guide explains how **`frontend-react`** works for a developer with little or no prior experience with **React 18**, **TypeScript**, **Vite**, **CSS variables**, or the **Web Audio API**.

---

## 1. Overview & Architecture

`frontend-react` is the **React Single-Page Application (SPA)** for Backgammon. It runs on **`http://localhost:5173`** during development.

Because it is an SPA, the browser downloads the JavaScript bundle once and updates the screen dynamically in JavaScript by calling JSON REST APIs:

```text
  Browser (http://localhost:5173)
       │
       ├──► /api/auth/*  ──► (Vite proxy / direct CORS) ──► auth-service (:8081)
       └──► /api/*       ──► (Vite proxy / direct CORS) ──► backend (:8080)
```

---

## 2. Software Stack Crash Course

### React 18 & JSX/TSX
- A React UI is built from **components** — plain TypeScript functions that return HTML-like markup called **JSX** (in `.tsx` files).
- **Unidirectional data flow**: `App.tsx` owns the main state (logged-in user, current `GameState`, analysis, modals) and passes data **down** via **props** and receives clicks **up** via **callback functions** (like `onSelectPoint`, `onRoll`).
- When state changes, React efficiently re-renders only the parts of the DOM that changed.

### React Hooks Used Here
- **`useState(initial)`**: stores data that triggers a re-render when updated (e.g., `game`, `selectedFrom`, `error`).
- **`useEffect(fn, deps)`**: runs side effects *after* rendering — checking the saved JWT on boot, scheduling the automatic CPU move `setTimeout`, or fetching Training Mode hints when the dice change.
- **`useRef(initial)`**: stores mutable values that do **not** trigger a re-render (e.g., request sequence numbers to ignore stale responses, or `didInitRef` so React StrictMode doesn't create two games on startup).
- **`useCallback` / `useMemo`**: caches functions and derived lists so components stay fast.

### TypeScript
TypeScript adds compile-time types to JavaScript (`src/types/game.ts`, `src/types/auth.ts`). If the backend response shape changes, `npm run build` (`tsc && vite build`) catches mismatches before you even open the browser.

### Vite (`vite.config.ts`)
Vite is the dev server and bundler. It gives instant hot-reload during development and proxies `/api/auth` → `127.0.0.1:8081` and `/api` → `127.0.0.1:8080` with keep-alive logging to `games/vite-proxy-errors.log`.

### CSS Variables Theming & Web Audio API
- All **10 board themes** work by setting CSS custom properties (`--board-felt`, `--board-frame`, `--point-dark`, `--point-light`) on the board wrapper. Switching themes is instantaneous with zero extra CSS files.
- `src/utils/soundEffects.ts` synthesizes dice clatter, checker clicks, hits, and bear-off chimes directly in the browser using the **Web Audio API** — no MP3 files needed.

---

## 3. Project Layout & File-by-File Tour

```text
frontend-react/
├── package.json                                   # Dependencies (react 18, vite 6, typescript 5.7)
├── vite.config.ts                                 # Dev server (port 5173) & API proxy config
├── index.html                                     # Single HTML host with <div id="root">
└── src/
    ├── main.tsx                                   # Mounts <App /> into #root
    ├── App.tsx                                    # Root state, API orchestration, CPU loop, layout
    ├── App.css                                    # Global styles & theme variable rules
    ├── api/
    │   ├── authApi.ts                             # register/login/me/logout + localStorage JWT
    │   └── gameApi.ts                             # All /api/games & /api/matches calls + retry/sync
    ├── types/
    │   ├── auth.ts                                # AuthUser, AuthResponse, AuthMode
    │   └── game.ts                                # GameState, Analysis, StudyReport, BOARD_THEMES
    ├── utils/
    │   └── soundEffects.ts                        # Web Audio API sound synthesizer
    └── components/
        ├── AuthScreen.tsx                         # Sign In / Create Account form
        ├── Controls.tsx                           # Turn badge, scoreboard, Resign/Reset/New Match
        ├── OptionsMenu.tsx                        # Settings popover (mode, CPU, length, theme, coaching)
        ├── Board.tsx                              # Interactive 24-point board, bar, cube, overlays
        ├── GraphicalDice.tsx                      # 3x3 pip grid dice with roll shuffle animation
        ├── AnalysisPanel.tsx                      # Live GNUbg move analysis & Training hints
        ├── AnalysisBoard.tsx                      # Read-only board with SVG move arrows
        ├── MatchHistoryPage.tsx                   # Paginated match list with filters & theme picker
        ├── MatchAnalysisView.tsx                  # Full-match review with Checker/Cube tabs & COACH
        ├── MatchStudyReportModal.tsx              # Trends chart, leaks, key moments, Ask Coach chat
        ├── NewMatchModal.tsx                      # New match setup dialog
        └── ResignModal.tsx                        # Resign points dialog
```

---

## 4. Walkthrough of Key Flows

### Flow A: Click-to-Move on the Board
1. User clicks a point in `Board.tsx` → calls `onSelectPoint(pointIndex)`.
2. `App.tsx` checks if `selectedFrom` is empty:
   - If the clicked point is a 2-checker `pointMakeOptions` target, it sends `POST /api/games/{id}/move-batch`.
   - Otherwise, if the point has legal moves, it stores `selectedFrom`.
3. User clicks a highlighted destination → `App.tsx` calls `gameApi.makeMove(...)` (or `makeMoveBatch` for combined dice moves), plays wood-click/hit/bear-off sound, and replaces `game` state with the backend's new `GameState`.

### Flow B: Automatic CPU Turns (1-Player Mode)
A `useEffect` in `App.tsx` watches `game`, `isCpuTurn`, `analysisLoading`, and `pendingRedoDecision`. When it is the CPU's turn and analysis isn't paused, it waits `550ms`–`600ms`, calls `executeCpuStep()`, updates `game`, and the effect automatically schedules the next step until the CPU turn ends.

### Flow C: Auth & Session Expiry
`authApi.ts` stores the JWT in `localStorage` under `backgammon.authToken`. Every `gameApi.ts` call attaches `Authorization: Bearer <token>`. If any call gets `401 Unauthorized`, `notifyUnauthorized()` clears the token and returns the user to `AuthScreen`.

---

## 5. Running, Building & Debugging Locally

Requirements: **Node.js 18+**, **npm**.

```powershell
# Start together with auth-service and backend (default frontend)
.\start.ps1
# or explicitly:
.\start.ps1 -Frontend react

# Or run standalone (with auth-service and backend already running)
cd frontend-react
npm install
npm run dev        # http://localhost:5173
npm run build      # Type-check (tsc) + production bundle in dist/
```

**Windows note:** If PowerShell blocks `npm.ps1`, use `npm.cmd run dev` or `cmd /c "npm run dev"`.

---

## 6. Common Pitfalls & First-Change Cookbook

### Common Pitfalls
- **Double game creation in dev**: React `<StrictMode>` intentionally mounts effects twice in dev mode. `didInitRef` in `App.tsx` prevents creating two orphan matches.
- **Stale API responses**: Rapid clicks or mode toggles can return out of order. Notice `analysisNonceRef` / `suggestionNonceRef` — increment and compare before calling `setState`.
- **Board preview mode**: While previewing `original` / `played` / `best` / `suggested`, `Board.tsx` renders `previewBoard` instead of `game` and disables clicking.

### First-Change Cookbook
- **Add a new board color theme**: Append a `BoardTheme` entry to `BOARD_THEMES` in `src/types/game.ts`. It appears automatically in `OptionsMenu` and `MatchHistoryPage`!
- **Add a new sound effect**: Add a sound type + synth function in `src/utils/soundEffects.ts` and call `playSoundEffect(...)`.
- **Change a button or layout**: Edit the component in `src/components/` and styling in `src/App.css`.
