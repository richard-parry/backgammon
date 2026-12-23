# `backend` Developer Guide

Welcome! This guide explains how **`backend`** works for a developer with little or no prior experience with **Spring Boot 3**, **Spring Security JWT filters**, **JPA/H2**, **GNU Backgammon neural networks**, or the **Gemini Interactions API**.

---

## 1. Overview & Architecture

`backend` is the heart of the Backgammon application. Running on **`http://localhost:8080`**, it handles:
- **Game Rules Engine**: legal move generation, bar re-entry, hitting, bearing off, undo/confirm/redo, doubling cube, Crawford rule, resignation.
- **CPU AI Engine**: embedded **GNU Backgammon neural network** (`gnubg.wd`) evaluating positions at 0-ply and 1-ply.
- **Live Coaching & Full-Match Analysis**: blunder detection, feature comparisons, plain-English explanations, pre-move training hints, and full `.mat` match reviews.
- **Post-Match & Multi-Match Study Reports**: trend analysis powered by the **Gemini 4 Interactions API** (with automatic local GNUbg fallback if no API key is configured).
- **Persistence**: saves matches, games, `.mat` transcripts, and user statistics in an on-disk H2 database (`data/backgammondb.mv.db`).

```text
Frontends (React 5173 / Angular 4200 / JSF 8082) & mat-importer CLI
                 │  Authorization: Bearer <JWT from auth-service>
                 ▼
     ┌──────────────────────────────────────────────────────────┐
     │                    backend (:8080)                       │
     │  JwtAuthenticationFilter (verifies JWT signature)        │
     │       │                                                  │
     │  Controllers (/api/games, /api/matches, /api/imports)    │
     │       │                                                  │
     │  GameService ──► BackgammonEngine (rules & snapshots)    │
     │       ├────────► CpuPlayerService ──► GnuBgEngine (.wd)  │
     │       ├────────► MoveAnalysisService / FullMatchAnalysis │
     │       ├────────► MatchStudyReportService ──► Gemini API  │
     │       └────────► GamePersistenceService ──► H2 Database  │
     └──────────────────────────────────────────────────────────┘
```

---

## 2. Software Stack Crash Course

### Spring Boot 3 & Stateless JWT Verification
- Every request passes through `JwtAuthenticationFilter` **before** reaching a controller.
- It reads `Authorization: Bearer <token>`, verifies the HMAC-SHA256 signature with `JwtTokenVerifier` (using the same `AUTH_JWT_SECRET` as `auth-service`), and attaches an `AuthenticatedUser` object to Spring Security's context.
- Controllers receive the signed-in user automatically via `@AuthenticationPrincipal AuthenticatedUser user`.
- `/api/imports/**` additionally requires `ROLE_SYSTEM` (used only by `mat-importer`).

### How the Backgammon Board Is Represented
- `points` is an `int[24]` array indexed `0..23`:
  - **Positive numbers** (`+1..+15`) = **WHITE** checkers. White moves from `23 → 0` and bears off past `0`.
  - **Negative numbers** (`-1..-15`) = **BLACK** checkers. Black moves from `0 → 23` and bears off past `23`.
- Special point constants in API payloads:
  - `BAR_POINT = -1` (re-entering from the bar)
  - `BEAR_OFF_POINT = 24` (removing a checker off the board)

### GNU Backgammon Neural Network (`gnubg.wd`)
- Inside `src/main/resources/gnubg/gnubg.wd` sits the classic GNU Backgammon neural network weights file.
- `GnuBgNeuralNet` loads those weights once at startup and evaluates any board snapshot into **5 probabilities**: Win, Win Gammon, Win Backgammon, Lose Gammon, Lose Backgammon.
- **0-ply** scores every legal resulting board directly. **1-ply** simulates all 21 opponent dice replies and picks the move maximizing equity against the opponent's best response.
- **Difficulty Levels**: `BEGINNER` & `INTERMEDIATE` add calibrated noise to GNUbg's rankings; `ADVANCED` uses pure 0-ply; `EXPERT` uses 1-ply lookahead.

### Gemini Interactions API (`com.google.genai:google-genai:2.6.0`)
- Used only by **Study Reports** (`GeminiStudyClient`).
- When `GOOGLE_API_KEY` (or `GEMINI_API_KEY`) is set, it sends grounded GNUbg statistics and key moments to Gemini (`gemini-4-hydrogen` fast or `gemini-4-neon` deep).
- Follow-up chat (`POST /api/games/{id}/study-report/ask`) passes `previousInteractionId` so Gemini remembers the whole report context across turns.
- If the API key is missing or the call fails, `MatchStudyReportService` automatically falls back to a deterministic local GNUbg report.

### Jellyfish `.mat` Format
`.mat` is the standard plain-text transcript format used by GNU Backgammon, Backgammon Galaxy, and eXtreme Gammon. `backend` both **exports** `.mat` files (`JellyfishMatFormatter`) and **parses** them (`JellyfishMatParser`) for imports, full-match analysis, and multi-match study reports.

---

## 3. Project Layout & Package Tour

```text
backend/
├── pom.xml                                        # Spring Boot 3.4.3, H2, google-genai 2.6.0
└── src/main/
    ├── java/com/backgammon/
    │   ├── BackgammonApplication.java             # App entry point
    │   ├── config/                                # CorsConfig & H2 data directory resolver
    │   ├── security/                              # JwtTokenVerifier, JwtAuthenticationFilter, SecurityConfig
    │   ├── controller/
    │   │   ├── GameController.java                # /api/games/* live play, CPU, coaching, study report
    │   │   ├── MatchHistoryController.java        # /api/matches/* history, pagination, star, full analysis
    │   │   ├── MatImportController.java           # /api/imports/mat* (ROLE_SYSTEM only)
    │   │   ├── ClientLogController.java           # /api/client-logs browser error reporting
    │   │   └── GlobalExceptionHandler.java        # Clean JSON error responses
    │   ├── service/GameService.java               # Orchestrates engine, CPU, logging, persistence
    │   ├── engine/                                # BackgammonEngine rules & EngineSnapshot undo/redo
    │   ├── strategy/CpuPlayerService.java         # Translates CpuLevel into GNUbg move/cube choices
    │   ├── gnubg/                                 # GnuBgNeuralNet, GnuBgInputs, GnuBgEngine
    │   ├── analysis/                              # BlunderClassifier, FeatureExtractor, MoveAnalysisService,
    │   │                                          # FullMatchAnalysisService, GeminiStudyClient, StudyReport
    │   ├── mat/ & logging/                        # Jellyfish .mat parsing/formatting, match logs
    │   ├── model/                                 # GameState, MoveOption, CpuLevel, Player, etc.
    │   └── persistence/                           # JPA entities (MatchEntity, GameEntity, UserMatchResultEntity)
    └── resources/
        ├── application.properties                 # Port 8080, timeouts, Gemini config, JWT secret
        ├── application-local.properties           # Enables /h2-console under "local" profile
        └── gnubg/gnubg.wd                         # Embedded GNU Backgammon neural network weights
```

---

## 4. Walkthrough of Key Flows

### Flow A: Playing & Confirming a Turn
1. Client sends `POST /api/games/{id}/move` (or `/move-batch` for 2-checker point-making or combined dice moves).
2. `GameService` validates it is the right player's turn and delegates to `BackgammonEngine.applyMove(...)`.
3. Every individual move saves an `EngineSnapshot` so `POST /api/games/{id}/undo` can roll back cleanly before confirmation.
4. When dice are spent, status becomes `WAITING_FOR_CONFIRM`.
5. `POST /api/games/{id}/confirm` locks the turn, keeps a redo snapshot (so Analysis Mode can offer **Redo Move** after a mistake), appends to the `.mat` match log in `games/`, and updates H2 persistence.

### Flow B: Live Move Analysis (`POST /api/games/{id}/analyze`)
1. `MoveAnalysisService` restores the `EngineSnapshot` from just before the player's last confirmed turn.
2. `GnuBgEngine` scores every legal play and ranks them by equity.
3. `BlunderClassifier` compares `bestEquity - playedEquity` against the chosen threshold (`0.04`, `0.08`, or `0.12`).
4. `FeatureExtractor` computes pip count, blots, primes, anchors, shots, and wastage deltas.
5. `ExplanationService` turns those deltas into simple coaching text (`race`, `board`, `threat`, `coachTip`).

### Flow C: Full-Match Analysis (`GET /api/matches/{matchId}/analysis`)
1. `FullMatchAnalysisService` checks that the match belongs to `@AuthenticationPrincipal AuthenticatedUser`.
2. It parses the saved Jellyfish `.mat` transcript into events (checker plays, doubles, takes, drops).
3. It replays the match event by event using `GnuBgEngine` (0-ply by default for speed), computing PR (Performance Rating) and skill tier for both players.
4. When a user clicks **COACH** or toggles **1P** in the UI, `GET /api/matches/{matchId}/analysis/turn` re-evaluates just that single move at higher depth.

---

## 5. Running, Building, Testing & Debugging Locally

```bash
cd backend
mvn spring-boot:run -Dspring-boot.run.profiles=local

# Run tests
mvn test
```

**Optional Gemini configuration (PowerShell):**
```powershell
$env:GOOGLE_API_KEY = "your-api-key"
```

**Inspecting the H2 database while running:**
- URL: `http://localhost:8080/h2-console`
- JDBC URL: `jdbc:h2:file:<repo-root>/data/backgammondb;AUTO_SERVER=TRUE`
- User: `sa`, Password: *(blank)*

**Logs to check when debugging:**
- `games/` (gitignored) — one `.log`/`.mat` file per match with rolls, moves, doubles, and exceptions.
- `games/.study-cache/` — cached per-match GNUbg evaluations for fast multi-match study reports.

---

## 6. Common Pitfalls & First-Change Cookbook

### Common Pitfalls
- **HTTP 401 on every endpoint**: Missing `Authorization: Bearer <token>` header, expired JWT, or mismatched `AUTH_JWT_SECRET`.
- **HTTP 403 on `/api/imports/mat`**: Only `ROLE_SYSTEM` tokens are allowed on import routes.
- **CORS error from a new frontend**: Update `CorsConfig.java` (`allowedOrigins` and `allowedMethods`).
- **Slow first Study Report**: Multi-match reports run GNUbg evaluations once per match and cache them under `games/.study-cache/`. Subsequent runs are much faster.

### First-Change Cookbook
- **Add a new API endpoint for a game**:
  1. Add the method to `GameService.java`.
  2. Expose it with `@GetMapping`/`@PostMapping` in `GameController.java`.
  3. Add matching calls in whichever frontend(s) need it (`frontend-react/`, `frontend-angular/`, `frontend-jsf/`).
- **Tune blunder thresholds or labels**:
  - Look at `BlunderClassifier.java` in `com.backgammon.analysis`.
- **Adjust CPU difficulty strength**:
  - Look at `CpuPlayerService.java` in `com.backgammon.strategy`.
