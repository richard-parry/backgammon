# Backgammon

Simple Backgammon web application with a Spring Boot backend service and a React frontend.

## Project Structure

- `backend/` — Spring Boot 3 (Java 21, Maven) REST API and Backgammon rules engine
- `frontend/` — React + TypeScript + Vite web UI
- `start.ps1` / `start.sh` — Start both backend and frontend services together

## Quick Start (Both Services)

PowerShell (Windows):

```powershell
.\start.ps1
# Optional: specify a Spring profile for the backend (defaults to "local")
.\start.ps1 -Profile prod
```

Bash (Git Bash / macOS / Linux):

```bash
./start.sh
# Optional: specify a Spring profile for the backend (defaults to "local")
./start.sh --profile prod
```

The script checks for `mvn` and `npm`, runs `npm install` in `frontend/` if needed, starts both services (with the backend running under the `local` Spring profile by default), and stops both on `Ctrl+C`.

## Running the Backend

Requirements: Java 21, Maven 3.9+

```bash
cd backend
mvn spring-boot:run
```

The API runs on `http://localhost:8080`:

- `POST /api/games` — Create a new game (optional body: `{ "gameMode": "ONE_PLAYER" | "TWO_PLAYER", "cpuLevel": "BEGINNER" | "INTERMEDIATE" | "ADVANCED" | "EXPERT", "matchLength": 1 | 3 | 5 | 7 }`)
- `GET /api/games/{id}` — Fetch current game state
- `PUT /api/games/{id}/settings` — Update `gameMode`, `cpuLevel`, and/or `matchLength`
- `POST /api/games/{id}/roll` — Roll dice for the active player (human turn only in 1-player mode)
- `POST /api/games/{id}/move` — Make a move (`{ "fromPoint": 23, "toPoint": 20 }`, bar = `-1`, bear off = `24`)
- `POST /api/games/{id}/double` — Offer a double (multi-point matches when allowed)
- `POST /api/games/{id}/double/respond` — Accept or decline a pending double (`{ "accept": true | false }`)
- `POST /api/games/{id}/next-game` — Start the next game in a multi-point match after `GAME_OVER`
- `POST /api/games/{id}/cpu-step` — Execute one step (double decision, roll, or single move) of the CPU turn in 1-player mode
- `POST /api/games/{id}/cpu-turn` — Execute the entire CPU turn in 1-player mode
- `POST /api/games/{id}/reset` — Reset the match/game to the starting position
- `GET /api/games/gemini/status` — Check whether the Gemini API key is configured and list available models
- `POST /api/games/{id}/study-report` — Generate a Post-Match Study Report grounded on GNU Backgammon evaluations and the Jellyfish `.mat` transcript (uses Gemini 4 via the Interactions API when `GOOGLE_API_KEY` is set, with automatic local GNUbg fallback)
- `POST /api/games/{id}/study-report/ask` — Ask stateful follow-up coaching questions about the generated study report (`previousInteractionId`)

## Post-Match Study Report (Gemini API)

Click **Study Report** in the controls bar, analysis panel, or **Options** menu to generate a full-match review powered by GNU Backgammon neural network evaluations and the **Gemini Interactions API** (`com.google.genai:google-genai:2.6.0`).

- **Models**: Choose between **Fast · Hydrogen** (`gemini-4-hydrogen`, default) and **Deep · Neon** (`gemini-4-neon`).
- **Features**: Estimated PR & skill tier, position-type equity loss breakdown, recurring leaks, interactive key moments (**Before / Played / Best** board preview), personalized study drills, Markdown export (`.md`), and stateful **Ask Coach** follow-up Q&A.
- **Configuration**: Set `GOOGLE_API_KEY` (or `GEMINI_API_KEY`) in your environment before starting the backend:

```powershell
$env:GOOGLE_API_KEY = "your-api-key"
.\start.ps1
```

If no API key is configured (or the Gemini API call fails), the backend automatically falls back to a deterministic GNU Backgammon local study report.

## Game Modes, Match Length & Doubling

- **2 Players** — Local pass-and-play (default).
- **1 Player** — Human plays **WHITE**; CPU plays **BLACK** automatically using the embedded **GNU Backgammon neural network engine** (`gnubg.wd`).
- **Game Length** (configurable in the **Options** menu): **1**, **3**, **5**, or **7** points to win the match. Multi-point matches enable the **doubling cube** (with single/gammon/backgammon scoring and the **Crawford rule**).
- **Board Controls**: The **`roll`** button appears on the right half of the board and the **`Double`** button (plus **Take / Drop**) appears on the left half of the board directly over the felt. Graphical animated dice appear on the active player's half. The **doubling cube** sits on the **center bar** (top for Black, bottom for White, center when unowned).
- **Match Logs**: One log file per match is written to `games/` in the project root (gitignored), recording all rolls, movements, doubles, game/match results, and any exceptions with stack traces.
- **CPU Levels** (configurable in the **Options** menu):
  - **Beginner** — GNU Backgammon neural net with heavy noise for relaxed beginner-friendly play.
  - **Intermediate** — GNU Backgammon neural net with moderate inaccuracies.
  - **Advanced** — Pure 0-ply GNU Backgammon neural net and cube decisions.
  - **Expert** — 1-ply GNU Backgammon neural net lookahead and cube decisions.

Run backend tests:

```bash
cd backend
mvn test
```

## Running the Frontend

Requirements: Node.js 18+ and npm

```bash
cd frontend
npm install
npm run dev
```

Open `http://localhost:5173`. Vite proxies `/api/*` requests to `http://localhost:8080`.
