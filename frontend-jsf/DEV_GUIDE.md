# `frontend-jsf` (Spring Boot + Jakarta Faces / JSF) Developer Guide

Welcome! This guide explains how **`frontend-jsf`** works for a developer with little or no prior experience with **Jakarta Faces (JSF 4.0)**, **JoinFaces**, **Facelets (`.xhtml`)**, or **server-rendered Java web apps**.

---

## 1. Overview & Architecture

Unlike `frontend-react` (React) and `frontend-angular` (Angular), **`frontend-jsf`** is a **server-side rendered (SSR)** web application built with **Spring Boot 3.4.3** and **JoinFaces 5.4.5** (Jakarta Faces 4.0 / Mojarra).

Running on **`http://localhost:8082`**, it does **not** require Node.js or npm! Every page is rendered as HTML on the Java server. When a user clicks a button, the browser sends a tiny AJAX request to port `8082`, Java updates session state and calls `backend` (`:8080`), re-renders the updated HTML fragment on the server, and swaps it into the page.

```text
  Browser (http://localhost:8082)
       │  (NO JWT stored in browser! Session cookie JSESSIONID only)
       ▼
 ┌──────────────────────────────────────────────┐
 │      frontend-jsf (:8082) — Spring Boot      │
 │  JoinFaces (Mojarra 4.0) + Tomcat 10.1       │
 │  • Facelets (.xhtml) render HTML             │
 │  • @SessionScope beans hold JWT & game state │
 │  • Spring RestClient calls backend APIs      │
 └───────────────┬──────────────────┬───────────┘
                 │                  │
      /api/auth/*│                  │/api/games/*, /api/matches/*
                 ▼                  ▼
        auth-service (:8081)    backend (:8080)
```

---

## 2. Software Stack Crash Course

### Server-Side Rendering vs. Single-Page App (SPA)
In React/Angular, the **browser** stores the JWT in `localStorage`, holds `game` state in JavaScript, and calls `fetch('/api/...')`.
In JSF:
- The **Java server** holds your JWT, current `GameState`, analysis results, and modal states inside **HTTP Session beans** (`@SessionScope`).
- The browser only receives HTML + a `JSESSIONID` cookie.

### JoinFaces & Facelets (`.xhtml`)
- **JoinFaces** embeds Jakarta Faces (Mojarra 4.0) and Weld CDI inside Spring Boot's embedded Tomcat.
- Views live under **`src/main/resources/META-INF/resources/`** (required for executable Spring Boot JARs).
- **Facelets** templates are strict XML files using tag namespaces:
  - `xmlns:h="jakarta.faces.html"` — UI components (`<h:form>`, `<h:commandLink>`, `<h:inputText>`, `<h:panelGroup>`).
  - `xmlns:f="jakarta.faces.core"` — behaviors (`<f:ajax>`, `<f:viewAction>`, `<f:convertNumber>`).
  - `xmlns:ui="jakarta.faces.facelets"` — composition (`<ui:composition>`, `<ui:include>`, `<ui:repeat>`).

### Expression Language (`#{bean.property}`)
EL connects `.xhtml` markup to Java methods on Spring beans:
- `#{authBean.username}` calls `authBean.getUsername()` (and `setUsername(...)` on form submit).
- `#{playBean.rollDice}` invokes the `rollDice()` action method.
- **Important rule**: Tomcat 10.1 uses **Jakarta EL 5.0**, which does **NOT** resolve Java `record` accessors (`foo()`). That's why **every DTO in `com.backgammon.jsf.dto` is a plain Java POJO** with standard `getXxx()` / `isXxx()` / `setXxx()` methods!

### `<f:ajax>` Partial Page Updates
Every interactive link inside the board has:
```xml
<h:commandLink action="#{playBean.selectPoint(pt)}" styleClass="...">
    <f:ajax render=":playForm:playRoot" />
    ...
</h:commandLink>
```
When clicked, Faces sends an AJAX POST, runs the 6-phase JSF lifecycle (Restore View → Apply Request Values → Process Validations → Update Model → Invoke Application → Render Response), re-renders `#playForm:playRoot`, and returns only that HTML fragment to the browser.

### Tiny Client Bridge (`backgammon-jsf.js`)
Java handles 95% of the app. A small vanilla JS helper (`resources/js/backgammon-jsf.js`) handles the 4 things only a browser can do:
1. Synthesizing Web Audio sound effects after AJAX responses (`data-sound-nonce` / `data-sound-type`).
2. Scheduling the CPU auto-step timer (`data-cpu-auto-step="true"` clicks the hidden `cpuStepBtn`).
3. Triggering the dice roll CSS shuffle animation (`data-roll-nonce`).
4. Drawing SVG move arrows on `AnalysisBoard` (`data-arrows-json`) and `ArrowUp`/`ArrowDown`/`Escape` shortcuts.

---

## 3. Project Layout & File-by-File Tour

```text
frontend-jsf/
├── pom.xml                                        # Spring Boot 3.4.3 + JoinFaces 5.4.5
└── src/
    ├── main/
    │   ├── java/com/backgammon/jsf/
    │   │   ├── BackgammonJsfApplication.java      # Entry point
    │   │   ├── config/JsfWebConfig.java           # "/" redirect + /downloads/* endpoints for .mat / .md
    │   │   ├── client/
    │   │   │   ├── ApiClientException.java        # HTTP status + parsed error message
    │   │   │   ├── AuthApiClient.java             # RestClient calls to auth-service (:8081)
    │   │   │   └── GameApiClient.java             # RestClient calls to backend (:8080)
    │   │   ├── dto/                               # Standard Java POJOs (required for Jakarta EL 5.0)
    │   │   │   ├── AuthDtos.java
    │   │   │   ├── GameDtos.java                  # Includes BoardThemes catalog & option lists
    │   │   │   ├── AnalysisDtos.java
    │   │   │   ├── StudyReportDtos.java
    │   │   │   └── MatchHistoryDtos.java
    │   │   └── bean/
    │   │       ├── AuthBean.java                  # @SessionScope: login/register, JWT, user preferences
    │   │       ├── PlayBean.java                  # @SessionScope: live board, coaching, study report
    │   │       └── MatchHistoryBean.java          # @SessionScope: history list & full-match analysis
    │   └── resources/
    │       ├── application.properties             # Port 8082, auth/backend URLs, JoinFaces dev stage
    │       └── META-INF/resources/
    │           ├── templates/layout.xhtml         # Shared HTML shell (CSS + JS)
    │           ├── login.xhtml                    # Sign In / Create Account page
    │           ├── play.xhtml                     # Main Play page + hidden CPU trigger
    │           ├── analysis.xhtml                 # Match History / Full Analysis page
    │           ├── fragments/                     # Reusable Facelets includes
    │           │   ├── controls.xhtml, board.xhtml, options-menu.xhtml, analysis-panel.xhtml
    │           │   ├── new-match-modal.xhtml, resign-modal.xhtml, study-report-modal.xhtml
    │           │   └── match-history.xhtml, match-analysis.xhtml, analysis-board.xhtml
    │           └── resources/
    │               ├── css/backgammon.css         # Shared stylesheet + JSF commandLink resets
    │               └── js/backgammon-jsf.js       # Audio, CPU timer, dice anim, SVG arrows, hotkeys
    └── test/java/com/backgammon/jsf/
        ├── BackgammonJsfApplicationTests.java     # Boots server & verifies /login.xhtml returns 200
        └── PlayBeanAndDtosTest.java               # POJO Jackson deserialization & pip count tests
```

---

## 4. Walkthrough of Key Flows

### Flow A: Signing In & Session Isolation
1. Visiting `http://localhost:8082/` triggers `JsfWebConfig.rootRedirect()` → `/play.xhtml`.
2. `play.xhtml` runs `<f:viewAction action="#{playBean.ensureAuthenticated}" />`.
3. Because the user isn't logged in yet, it redirects to `/login.xhtml`.
4. Submitting the form calls `authBean.submitAuth()`, which calls `AuthApiClient` over HTTP, saves the JWT in `authBean`, increments `sessionVersion`, and redirects to `/play.xhtml?faces-redirect=true`.
5. `PlayBean` and `MatchHistoryBean` watch `authBean.getSessionVersion()`, so signing out cleanly wipes all stale state with zero circular bean dependencies.

### Flow B: File Downloads (`.mat` and `.md`)
JSF `<f:ajax>` requests expect XML partial-update responses, not binary file downloads. That's why **Export Jellyfish .mat** and **Download .md** are plain `<a href="...">` links served by Spring MVC controller methods in `JsfWebConfig.java` (`/downloads/game/{id}/mat`, `/downloads/match/{id}/mat`, `/downloads/study-report.md`).

---

## 5. Running, Building & Testing Locally

Requirements: **Java 21**, **Maven 3.9+**. *(No Node.js or npm required!)*

```powershell
# Start together with auth-service and backend
.\start.ps1 -Frontend jsf

# Or standalone (with auth-service and backend already running)
cd frontend-jsf
mvn spring-boot:run -Dspring-boot.run.profiles=local

# Run tests
mvn test
```

Open **`http://localhost:8082`**.

**Environment variables:**
- `BACKGAMMON_AUTH_URL` (default `http://127.0.0.1:8081`)
- `BACKGAMMON_BACKEND_URL` (default `http://127.0.0.1:8080`)

---

## 6. Common Pitfalls & First-Change Cookbook

### Common Pitfalls
- **EL `PropertyNotFoundException`**: Never use Java `record` types for DTOs referenced in `.xhtml` files — use POJOs with `getXxx()`/`isXxx()`.
- **XML parse errors in `.xhtml`**: Always escape `&` as `&amp;` and close every tag (e.g., `<span ...></span>` or `<br />`).
- **Boolean HTML attributes**: Write `aria-modal="true"` (not bare `aria-modal`).
- **Clickable blocks with nested HTML**: Use `<h:commandLink>` (not `<h:commandButton>`) because `<h:commandButton>` renders `<input type="submit">`, which cannot contain child elements.
- **Lists inside AJAX regions**: Always use `<ui:repeat>` (not JSTL `<c:forEach>`).

### First-Change Cookbook
- **Add a new board theme**: Append a `BoardTheme` to `BoardThemes.ALL` in `GameDtos.java`.
- **Add a new backend call**: Add the method in `GameApiClient.java`, expose a bean action/getter on `PlayBean` or `MatchHistoryBean`, and call it from a `.xhtml` fragment with `<f:ajax render=":playForm:playRoot" />`.
- **Add a new page**: Create `src/main/resources/META-INF/resources/my-page.xhtml` extending `/templates/layout.xhtml` and link to it with `<h:link outcome="/my-page" />`.
