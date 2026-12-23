# `frontend-angular` (Angular) Developer Guide

Welcome! This guide explains how **`frontend-angular`** works for a developer with little or no prior experience with **Angular**, **standalone components**, **Signals**, **Dependency Injection**, or the **Angular CLI**.

---

## 1. Overview & Architecture

`frontend-angular` is a feature-complete **Angular 22 Single-Page Application (SPA)** that mirrors the React frontend (`frontend-react/`). It runs on **`http://localhost:4200`** during development and talks to the exact same `auth-service` (`:8081`) and `backend` (`:8080`) APIs.

```text
  Browser (http://localhost:4200)
       │
       ├──► /api/auth/*  ──► (Angular dev proxy: proxy.conf.json) ──► auth-service (:8081)
       └──► /api/*       ──► (Angular dev proxy: proxy.conf.json) ──► backend (:8080)
```

---

## 2. Software Stack Crash Course

### Standalone Components (No `NgModule`s!)
Modern Angular uses **standalone components** (`standalone: true`): each component declares its own `imports: [...]` directly in its `@Component` decorator. There are no legacy `AppModule` files.

### Angular Template Syntax
Inside a component's `template` (or `.html` file):
- **`{{ expr }}`** — displays a value as text.
- **`[prop]="expr"`** — binds data *into* an HTML attribute or child component `@Input()`.
- **`(event)="handler($event)"`** — listens for DOM clicks or child component `@Output()` events.
- **`[class.active]="cond"`** — toggles a CSS class dynamically.
- **`@if (cond) { ... } @else { ... }`** — conditional rendering.
- **`@for (item of items; track item.id) { ... }`** — loops cleanly over arrays.

### Angular Signals & Zoneless Change Detection
Angular 22 runs **zoneless** by default — it doesn't monkey-patch `setTimeout`/`fetch`. Instead, state lives in **Signals**:
- `readonly game = signal<GameState | null>(null);` — read with `game()`, update with `game.set(next)` or `game.update(prev => ...)`.
- `readonly isCpuTurn = computed(() => ...);` — automatically recalculates whenever its source signals change.
- Whenever a signal updates (even inside an `async` API call or `setTimeout`), Angular knows *exactly* what to re-render.

### Services & Dependency Injection (`@Injectable` + `inject()`)
Shared logic (HTTP calls, auth token storage, Web Audio sounds) lives in `@Injectable({ providedIn: 'root' })` services. Angular creates one singleton instance of each service and hands it to any component that calls:
```ts
private readonly gameApi = inject(GameApiService);
```

### Angular CLI & Dev Proxy (`angular.json`, `proxy.conf.json`)
- `angular.json` tells `@angular/build` where the entry file (`src/main.ts`), global styles (`src/styles.css`), build budgets, and dev server settings live.
- `proxy.conf.json` forwards `/api/auth` → `http://127.0.0.1:8081` and `/api` → `http://127.0.0.1:8080` so the browser stays on `localhost:4200`.

---

## 3. Project Layout & File-by-File Tour

```text
frontend-angular/
├── package.json                                   # Angular 22, RxJS, TypeScript 6.0
├── angular.json                                   # Build, budgets, port 4200, proxyConfig
├── proxy.conf.json                                # Dev-server proxy to :8081 and :8080
├── tsconfig.json / tsconfig.app.json              # Strict TypeScript compiler configuration
└── src/
    ├── index.html                                 # Host page containing <app-root>
    ├── main.ts                                    # Bootstraps App component with appConfig
    ├── styles.css                                 # Shared Backgammon global stylesheet
    └── app/
        ├── app.config.ts                          # App-level providers
        ├── app.ts                                 # Root state signals, handlers, CPU timer loop
        ├── app.html                               # Top-level layout template
        ├── models/
        │   ├── auth.models.ts                     # AuthUser, AuthResponse, AuthMode
        │   └── game.models.ts                     # GameState, Analysis, StudyReport, BOARD_THEMES
        ├── services/
        │   ├── auth-api.service.ts                # Auth REST client + localStorage token management
        │   ├── game-api.service.ts                # Backend REST client + retry/sync + error logging
        │   └── sound-effects.service.ts           # Web Audio API sound synthesizer
        └── components/
            ├── auth-screen.component.ts           # Sign In / Create Account form
            ├── controls.component.ts              # Turn badge, scoreboard, action buttons
            ├── options-menu.component.ts          # Settings dropdown (click-outside & Escape close)
            ├── board.component.ts                 # Interactive board, bar, cube, overlays
            ├── graphical-dice.component.ts        # 3x3 pip grid dice with shuffle animation
            ├── analysis-panel.component.ts        # Live GNUbg coaching & Training hints
            ├── analysis-board.component.ts        # Static review board + SVG move arrows
            ├── match-history-page.component.ts    # Paginated match history & infinite scroll
            ├── match-analysis-view.component.ts   # Full match review, keyboard nav, COACH drawer
            ├── match-study-report-modal.component.ts # Trends SVG chart, leaks, drills, Ask Coach
            ├── new-match-modal.component.ts       # New match modal
            └── resign-modal.component.ts          # Resign modal
```

---

## 4. Walkthrough of Key Flows

### Flow A: React vs Angular Mental Model Comparison
| Concept | React (`frontend-react/`) | Angular (`frontend-angular/`) |
|---|---|---|
| State | `useState(val)` | `signal(val)` |
| Derived state | `const x = ...` / `useMemo` | `computed(() => ...)` |
| Pass data to child | `<Board game={game} />` | `<app-board [game]="g" />` |
| Child notifies parent | `<Board onRoll={handleRoll} />` | `<app-board (roll)="handleRoll()" />` |
| Shared API client | Module exports (`gameApi.ts`) | Injectable service (`inject(GameApiService)`) |
| Conditional UI | `{cond ? <A/> : <B/>}` | `@if (cond) { <app-a/> } @else { <app-b/> }` |

### Flow B: Startup & CPU Auto-Playback
1. `ngOnInit()` registers the 401 unauthorized handler and checks `localStorage` for `backgammon.authToken`.
2. If valid, `fetchCurrentUser()` resolves → sets `authUser` signal → calls `startNewGame()`.
3. `setGameAndSchedule(next)` updates the `game` signal and calls `scheduleBackgroundEffects()`, which:
   - Fetches Training Mode hints (move or double) when appropriate.
   - Starts a single `setTimeout` for `executeCpuStep()` when `isCpuTurn()` is true.

### Flow C: Full-Match Analysis Arrows
`AnalysisBoardComponent` implements `AfterViewInit`, `OnChanges`, and `OnDestroy`. After each input update (or container resize via `ResizeObserver`), `computeArrows()` measures point DOM elements and updates the `arrows` signal to draw crisp SVG arrows with merged multi-die chains.

---

## 5. Running, Building & Debugging Locally

Requirements: **Node.js 22.22+ / 24.15+ / 26+** and **npm**.

```powershell
# Start together with auth-service and backend
.\start.ps1 -Frontend angular

# Or standalone (with auth-service and backend already running)
cd frontend-angular
npm install
npm start          # Dev server on http://localhost:4200 with proxy.conf.json
npm run build      # Production build in dist/frontend-angular/
```

**Windows note:** If PowerShell blocks `npm.ps1`, run `npm.cmd start` or `cmd /c "npm start"`.

---

## 6. Common Pitfalls & First-Change Cookbook

### Common Pitfalls
- **UI didn't update after async code**: Make sure the variable read in the template is a **signal** (e.g. `myValue.set(...)`), not a plain class field mutated inside a Promise or `setTimeout`.
- **Import path depth**: Files in `src/app/components/` use `../models/...` and `../services/...` (one level up).
- **Proxy changes require restart**: Editing `proxy.conf.json` takes effect after restarting `npm start`.

### First-Change Cookbook
- **Add a new board theme**: Add it to `BOARD_THEMES` in `src/app/models/game.models.ts`.
- **Add a new component**: Create `src/app/components/my-widget.component.ts` with `standalone: true`, import it in the parent component's `imports: [...]` array, and use `<app-my-widget />`.
- **Add a new backend call**: Add the method to `src/app/services/game-api.service.ts` (auth headers and 401 handling are automatic!).
