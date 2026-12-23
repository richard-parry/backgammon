# `auth-service` Developer Guide

Welcome! This guide explains how **`auth-service`** works for a developer with little or no prior experience with **Java 21**, **Maven**, **Spring Boot 3**, **Spring Security**, **JPA/Hibernate**, **H2**, or **JWT authentication**.

---

## 1. Overview & Architecture

`auth-service` is the dedicated **user account and login microservice** for the Backgammon application. It runs on **`http://localhost:8081`** and stores user accounts in an on-disk **H2 database** at `<repo-root>/data/authdb.mv.db`.

It does **not** know anything about Backgammon rules. Its only job is:
1. Create user accounts (`register`) and store securely hashed passwords.
2. Verify login credentials (`login`) and issue signed **JWT (JSON Web Token)** passes.
3. Let frontends verify who is currently logged in (`/api/auth/me` and `/api/auth/validate`).
4. Provide a dedicated `SYSTEM` account used by `mat-importer` to look up target users (`/api/auth/system/users/{username}`).

```text
  React (5173) / Angular (4200) / JSF (8082) / mat-importer CLI
                           │
                           │  POST /api/auth/login or /register
                           ▼
             ┌───────────────────────────┐
             │   auth-service (:8081)    │
             │  Spring Boot + Security   │
             └─────────────┬─────────────┘
                           │
             returns signed JWT token ──► client sends "Authorization: Bearer <jwt>"
                           │              to backend (:8080)
                           ▼
             ┌───────────────────────────┐
             │  H2 DB (data/authdb)      │
             │  Table: user_accounts     │
             └───────────────────────────┘
```

Because `auth-service` and `backend` share the same secret key (`AUTH_JWT_SECRET`), `backend` can verify every token locally **without calling `auth-service` on every request**.

---

## 2. Software Stack Crash Course

### Java 21 & Maven
- **Maven** reads `pom.xml`, downloads libraries (`spring-boot-starter-web`, `h2`, etc.) from Maven Central, compiles your code, runs tests, and packages a runnable app.
- **`pom.xml`** declares `<parent>spring-boot-starter-parent:3.4.3</parent>`, which automatically picks compatible versions for Spring, Jackson (JSON), Tomcat, and JUnit.

### Spring Boot 3
Spring Boot runs an embedded **Tomcat web server** inside your Java process and wires objects together via **Dependency Injection (DI)**:
- `@RestController` handles HTTP requests and automatically converts Java objects to/from JSON.
- `@Service` holds business logic (like checking passwords and issuing tokens).
- `@Configuration` + `@Bean` register setup objects (like CORS rules and password hashing).
- When `AuthController` has a constructor taking `AuthService`, Spring automatically creates and passes in the single `AuthService` instance.

### Spring Security & BCrypt
- Passwords are **never** stored in plain text. `BCryptPasswordEncoder` turns `"secret123"` into a salted one-way hash like `$2a$10$...`.
- `AuthSecurityConfig.java` defines:
  - **CORS** (Cross-Origin Resource Sharing): which browser origins (`localhost:5173`, `localhost:4200`, `localhost:8082`, `localhost:3000`) are allowed to call this API.
  - **Stateless sessions**: the server keeps no login cookie; every authenticated request sends a Bearer token.
  - **Public endpoints**: `/api/auth/**` and (under the `local` profile) `/h2-console/**`.

### JWT (JSON Web Tokens)
A JWT is a signed string shaped like `header.payload.signature`:
- **Payload** (Base64-encoded JSON — *readable*, NOT encrypted!) holds user ID, username, role (`USER` or `SYSTEM`), issued time, and expiry.
- **Signature** is an **HMAC-SHA256** checksum created with `backgammon.auth.jwt-secret`. If anyone tampers with the payload, the signature check fails in `backend`.

### Spring Data JPA & H2
- **JPA/Hibernate** maps Java entity classes (`UserAccount`) directly to SQL tables (`user_accounts`).
- Extending `JpaRepository<UserAccount, String>` gives you `findByUsernameIgnoreCase`, `existsByUsernameIgnoreCase`, `save`, etc. with zero boilerplate SQL.
- **H2** is an embedded Java SQL database saved to disk at `data/authdb.mv.db`. Under `;AUTO_SERVER=TRUE`, external tools (DBeaver, IntelliJ) and the H2 web console can inspect it while the service is running.

---

## 3. Project Layout & File-by-File Tour

```text
auth-service/
├── pom.xml                                        # Maven dependencies & Spring Boot 3.4.3 parent
└── src/main/
    ├── java/com/backgammon/auth/
    │   ├── AuthServiceApplication.java            # Entry point (main method)
    │   ├── config/
    │   │   ├── AuthSecurityConfig.java            # BCrypt, CORS origins, stateless security rules
    │   │   ├── DataDirectoryEnvironmentPostProcessor.java # Resolves <repo-root>/data/authdb before DB init
    │   │   ├── DataDirectoryResolver.java         # Finds project root so H2 path works from any cwd
    │   │   └── SystemUserInitializer.java         # Ensures system-importer (ROLE_SYSTEM) exists on boot
    │   ├── controller/
    │   │   ├── AuthController.java                # REST routes under /api/auth/*
    │   │   └── AuthExceptionHandler.java          # Maps Java exceptions to clean JSON HTTP errors
    │   ├── dto/AuthModels.java                    # Request/response JSON shapes (Java records)
    │   ├── model/UserAccount.java                 # JPA entity mapped to user_accounts table
    │   ├── repository/UserAccountRepository.java  # Spring Data database queries
    │   ├── security/JwtTokenService.java          # Creates & validates HMAC-SHA256 JWT tokens
    │   └── service/
    │       ├── AuthExceptions.java                # Domain exceptions (Conflict, Unauthorized, etc.)
    │       └── AuthService.java                   # Core register/login/validate/lookup logic
    └── resources/
        ├── application.properties                 # Port 8081, H2 driver, JWT secret, system user
        ├── application-local.properties           # Enables /h2-console under "local" profile
        └── META-INF/spring.factories              # Registers DataDirectoryEnvironmentPostProcessor
```

---

## 4. Walkthrough of Key Flows

### Flow A: User Registration (`POST /api/auth/register`)
1. Browser/JSF sends `{ "username": "alice", "password": "secret" }`.
2. `AuthController.register()` validates input using `@Valid` annotations on `RegisterRequest`.
3. `AuthService.register()` checks `userAccountRepository.existsByUsernameIgnoreCase("alice")`; if taken, throws a conflict exception → `AuthExceptionHandler` returns `409 Conflict`.
4. Password is hashed with `passwordEncoder.encode(password)` (BCrypt).
5. `UserAccount` is saved to H2 with role `USER`.
6. `JwtTokenService` signs a JWT containing `sub`, `username`, `role`, `iat`, `exp`.
7. Returns `201 Created` with `{ token, tokenType: "Bearer", expiresInSeconds, user }`.

### Flow B: Login (`POST /api/auth/login`)
1. Client sends credentials.
2. `AuthService.login()` loads the user from H2 and checks `passwordEncoder.matches(raw, hash)`.
3. On mismatch, returns `401 Unauthorized` with a generic error message (so attackers can't tell if a username exists).
4. On success, returns `200 OK` with a fresh JWT.

### Flow C: Startup Initialization (`SystemUserInitializer`)
On every startup, `SystemUserInitializer` checks `backgammon.auth.system-user.enabled` (default `true`). If the `system-importer` account doesn't exist yet, it creates it with role `SYSTEM`. `mat-importer` logs in with this account to import `.mat` files via `backend`.

---

## 5. Running, Building, Testing & Debugging Locally

Requirements: **Java 21**, **Maven 3.9+**.

```bash
# Run auth-service with local profile (enables H2 console at http://localhost:8081/h2-console)
cd auth-service
mvn spring-boot:run -Dspring-boot.run.profiles=local

# Run tests
mvn test
```

**Inspecting the H2 database while running:**
- URL: `http://localhost:8081/h2-console`
- JDBC URL: `jdbc:h2:file:<repo-root>/data/authdb;AUTO_SERVER=TRUE`
- User: `sa`, Password: *(blank)*

**Environment variables:**
- `AUTH_JWT_SECRET` — HMAC secret (must be ≥ 32 bytes and **identical** in `auth-service` and `backend`).
- `AUTH_JWT_EXPIRATION_MS` — Token lifetime in milliseconds (default `86400000` = 24 hours).
- `AUTH_SYSTEM_USER_ENABLED`, `AUTH_SYSTEM_USER_USERNAME`, `AUTH_SYSTEM_USER_PASSWORD` — System importer account settings.

---

## 6. Common Pitfalls & First-Change Cookbook

### Common Pitfalls
- **401 errors on `backend` right after login**: Usually `AUTH_JWT_SECRET` differs between `auth-service` and `backend`.
- **CORS error in browser**: Add the frontend origin (e.g., `http://localhost:XXXX`) to `corsConfigurationSource()` in `AuthSecurityConfig.java`.
- **Changing `UserAccount` fields**: `spring.jpa.hibernate.ddl-auto=update` adds new columns automatically, but won't drop/rename old ones safely. For clean local testing you can delete `data/authdb.mv.db` while stopped.

### First-Change Cookbook
- **Add a new user profile field (e.g. `displayName`)**:
  1. Add the column field + getter/setter to `UserAccount.java`.
  2. Add it to `UserProfileResponse` in `AuthModels.java`.
  3. Populate it in `AuthService.toUserProfile(...)`.
  4. Add/update unit tests in `src/test/`.
- **Allow a new frontend port (e.g. `5174`)**:
  - Update `config.setAllowedOrigins(...)` in `AuthSecurityConfig.java`.
