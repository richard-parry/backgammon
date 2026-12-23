# `mat-importer` Developer Guide

Welcome! This guide explains how **`mat-importer`** works for a developer with little or no prior experience with **Java CLI apps**, **Maven fat JARs**, **`java.net.http.HttpClient`**, or **system-role REST authentication**.

---

## 1. Overview & Architecture

`mat-importer` is a **standalone command-line tool** that imports external Jellyfish `.mat` backgammon match files into the application.

Crucially, it does **not** touch the H2 database directly! Instead, it talks over HTTP to the running `auth-service` and `backend` APIs so that all validation, hashing, parsing, and duplicate checks live in one place.

```text
  external-games/*.mat
          │
          ▼
 ┌──────────────────────┐
 │   mat-importer CLI   │  1. Logs in as system-importer (ROLE_SYSTEM)
 │   (Java 21 JAR)      │ ─────────────────────────────────────────────► auth-service (:8081)
 │                      │ ◄───────────────── Bearer JWT ────────────────
 │                      │
 │                      │  2. GET /api/imports/mat/exists?contentHash=..
 │                      │  3. POST /api/imports/mat
 │                      │ ─────────────────────────────────────────────► backend (:8080)
 └──────────────────────┘                                                       │
                                                                                ▼
                                                                     H2 (data/backgammondb)
```

---

## 2. Software Stack Crash Course

### Standalone Java CLI (no web server!)
Unlike `auth-service` and `backend`, `mat-importer` does **not** start Tomcat or Spring Boot at runtime. It has a simple `main(String[] args)` method in `MatImporterCli.java` that parses flags, runs the import loop, prints a summary, and exits with code `0` (all succeeded) or `1` (errors occurred).

### Executable "Fat" JAR (`spring-boot-maven-plugin`)
Even without Spring Boot at runtime, `pom.xml` uses `spring-boot-maven-plugin`'s `repackage` goal to bundle `jackson-databind` and all classes into one self-contained JAR:
```text
mat-importer/target/backgammon-mat-importer-0.1.0-SNAPSHOT.jar
```
So you can run it anywhere with a single `java -jar ...` command.

### Built-in Java HTTP Client & Jackson
- **`java.net.http.HttpClient`** (built into Java 11+) sends GET and POST requests without extra HTTP libraries.
- **Jackson `ObjectMapper`** (with `JavaTimeModule`) converts Java objects and timestamps to/from JSON.

### `ROLE_SYSTEM` Authentication & Duplicate Protection
- Normal player accounts have role `USER` and cannot call `/api/imports/mat`.
- `auth-service` creates a special `system-importer` account (`ROLE_SYSTEM`) on startup.
- Before uploading a file, `MatContentHash` computes a normalized **SHA-256 hash** of the `.mat` file.
- `BackendImportClient` checks `/api/imports/mat/exists` first (and `backend` also checks `(source_site, external_match_id)` and returns `409 Conflict` on duplicates). Re-running the importer on the same folder safely skips already-imported files.

---

## 3. Project Layout & File-by-File Tour

```text
mat-importer/
├── pom.xml                                        # Jackson + JUnit 5 + repackage fat JAR config
└── src/
    ├── main/java/com/backgammon/importer/
    │   ├── MatImporterCli.java                    # main() entry point, exits 0 or 1
    │   ├── ImporterConfig.java                    # Parses CLI flags (--target-user, --dry-run, -r, etc.)
    │   ├── MatImportRunner.java                   # Orchestrates directory scan, auth, dedup, import summary
    │   ├── SystemAuthClient.java                  # Logs into auth-service as ROLE_SYSTEM
    │   ├── BackendImportClient.java               # Calls /api/imports/mat/exists and /api/imports/mat
    │   └── MatContentHash.java                    # Normalized SHA-256 hashing for duplicate detection
    └── test/java/com/backgammon/importer/
        └── MatImporterCliTest.java                # CLI parsing & end-to-end mock HTTP server tests
```

Convenience wrapper scripts live in the **repo root**:
- `import-mat.ps1` (Windows PowerShell)
- `import-mat.sh` (Bash / Git Bash / macOS / Linux)

---

## 4. Walkthrough of an Import Run

1. You run `.\import-mat.ps1 --target-user alice external-games`.
2. `ImporterConfig.parse(args)` reads the path, optional flags (`--target-user`, `--player`, `--dry-run`, `-r` recursive, URLs, credentials), and validates them.
3. `MatImportRunner` collects all `.mat` files in the target path.
4. `SystemAuthClient` sends `POST /api/auth/login` to `auth-service` and stores the returned `ROLE_SYSTEM` Bearer JWT.
5. For each `.mat` file:
   - Computes the normalized SHA-256 hash (`MatContentHash`).
   - Calls `GET /api/imports/mat/exists`. If already present, prints `SKIP` and moves on.
   - If `--dry-run` is set, stops before writing.
   - Otherwise sends `POST /api/imports/mat` with the file content, metadata, and optional target user/perspective player.
6. Prints totals (`imported`, `skipped`, `failed`).

---

## 5. Running, Building & Testing Locally

Make sure `auth-service` (`:8081`) and `backend` (`:8080`) are running first (e.g., via `.\start.ps1`).

```powershell
# Build & test
cd mat-importer
mvn test

# Package the executable JAR
mvn package

# Import using the wrapper script (from repo root)
.\import-mat.ps1 external-games
.\import-mat.ps1 --dry-run -r external-games
.\import-mat.ps1 --target-user alice --player daison path\to\match.mat
```

Or run the JAR directly:
```bash
java -jar mat-importer/target/backgammon-mat-importer-0.1.0-SNAPSHOT.jar --help
```

---

## 6. Common Pitfalls & First-Change Cookbook

### Common Pitfalls
- **Connection refused**: `auth-service` or `backend` is not running on `8081`/`8080`.
- **401 login error for `system-importer`**: Ensure `AUTH_SYSTEM_USER_PASSWORD` matches between `auth-service` and the flags/env vars passed to `mat-importer`.
- **Re-running after adding a flag**: Wrapper scripts build the JAR if missing, so run `mvn package` in `mat-importer` after editing Java source files.

### First-Change Cookbook
- **Add a new CLI flag (e.g. `--source-site`)**:
  1. Add the field, parsing case, and usage line in `ImporterConfig.java`.
  2. Pass it in `MatImportRunner.java` to `BackendImportClient.java`.
  3. Add a test case in `MatImporterCliTest.java`.
