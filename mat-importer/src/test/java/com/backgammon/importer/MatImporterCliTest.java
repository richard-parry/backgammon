package com.backgammon.importer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class MatImporterCliTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @TempDir
    Path tempDir;

    private HttpServer authServer;
    private HttpServer backendServer;
    private String authUrl;
    private String backendUrl;

    private final Set<String> importedHashes = ConcurrentHashMap.newKeySet();
    private final Set<String> forceConflictFilenames = ConcurrentHashMap.newKeySet();
    private final Set<String> forceFailFilenames = ConcurrentHashMap.newKeySet();
    private final List<JsonNode> receivedImports = new ArrayList<>();
    private final AtomicInteger postCount = new AtomicInteger(0);
    private boolean rejectLogin = false;

    @BeforeEach
    void startServers() throws IOException {
        authServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        authServer.createContext("/api/auth/login", this::handleLogin);
        authServer.createContext("/api/auth/system/users/", this::handleLookupUser);
        authServer.start();
        authUrl = "http://127.0.0.1:" + authServer.getAddress().getPort();

        backendServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        backendServer.createContext("/api/imports/mat/exists", this::handleExists);
        backendServer.createContext("/api/imports/mat", this::handleImport);
        backendServer.start();
        backendUrl = "http://127.0.0.1:" + backendServer.getAddress().getPort();
    }

    @AfterEach
    void stopServers() {
        if (authServer != null) {
            authServer.stop(0);
        }
        if (backendServer != null) {
            backendServer.stop(0);
        }
    }

    @Test
    void importsSingleFileSuccessfullyAndSkipsDuplicateOnSecondRun() throws Exception {
        Path matFile = tempDir.resolve("single.mat");
        Files.writeString(matFile, sampleMat("101"), StandardCharsets.UTF_8);

        RunOutput first = execCli(
                "--auth-url", authUrl,
                "--backend-url", backendUrl,
                "--system-user", "system-importer",
                "--system-password", "secret",
                "--target-user", "alice",
                "--player", "daison",
                matFile.toString()
        );
        assertThat(first.exitCode).isZero();
        assertThat(first.stdout).contains("[IMPORTED] single.mat");
        assertThat(first.stdout).contains("Summary: Total=1, Imported=1, Skipped=0, Failed=0");
        assertThat(receivedImports).hasSize(1);
        assertThat(receivedImports.get(0).get("targetUserId").asText()).isEqualTo("uid-alice");
        assertThat(receivedImports.get(0).get("targetUsername").asText()).isEqualTo("alice");
        assertThat(receivedImports.get(0).get("playerName").asText()).isEqualTo("daison");

        RunOutput second = execCli(
                "--auth-url", authUrl,
                "--backend-url", backendUrl,
                "--system-user", "system-importer",
                "--system-password", "secret",
                matFile.toString()
        );
        assertThat(second.exitCode).isZero();
        assertThat(second.stdout).contains("[SKIP] single.mat");
        assertThat(second.stdout).contains("Summary: Total=1, Imported=0, Skipped=1, Failed=0");
        assertThat(postCount.get()).isEqualTo(1);
    }

    @Test
    void importsDirectoryInOrderIgnoresNonMatAndHandlesConflictAndDryRun() throws Exception {
        Path dir = tempDir.resolve("batch");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("b.mat"), sampleMat("202"), StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("a.mat"), sampleMat("201"), StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("c_conflict.mat"), sampleMat("203"), StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("ignore.txt"), "not a mat file", StandardCharsets.UTF_8);
        forceConflictFilenames.add("c_conflict.mat");

        // Dry run does not POST
        RunOutput dry = execCli(
                "--auth-url", authUrl,
                "--backend-url", backendUrl,
                "--dry-run",
                dir.toString()
        );
        assertThat(dry.exitCode).isZero();
        assertThat(dry.stdout).contains("[DRY-RUN] a.mat");
        assertThat(dry.stdout).contains("[DRY-RUN] b.mat");
        assertThat(dry.stdout).contains("[DRY-RUN] c_conflict.mat");
        assertThat(dry.stdout).doesNotContain("ignore.txt");
        assertThat(postCount.get()).isZero();

        // Actual run imports a and b, skips c_conflict via 409
        RunOutput run = execCli(
                "--auth-url", authUrl,
                "--backend-url", backendUrl,
                dir.toString()
        );
        assertThat(run.exitCode).isZero();
        assertThat(run.stdout).contains("[IMPORTED] a.mat");
        assertThat(run.stdout).contains("[IMPORTED] b.mat");
        assertThat(run.stdout).contains("[SKIP] c_conflict.mat");
        assertThat(run.stdout).contains("Summary: Total=3, Imported=2, Skipped=1, Failed=0");
        assertThat(receivedImports.get(0).get("filename").asText()).isEqualTo("a.mat");
        assertThat(receivedImports.get(1).get("filename").asText()).isEqualTo("b.mat");
    }

    @Test
    void returnsNonZeroOnInvalidPathAuthFailureAndBackendError() throws Exception {
        RunOutput missing = execCli(tempDir.resolve("missing.mat").toString());
        assertThat(missing.exitCode).isEqualTo(1);
        assertThat(missing.stderr).contains("does not exist");

        Path matFile = tempDir.resolve("err.mat");
        Files.writeString(matFile, sampleMat("301"), StandardCharsets.UTF_8);

        rejectLogin = true;
        RunOutput authFail = execCli(
                "--auth-url", authUrl,
                "--backend-url", backendUrl,
                matFile.toString()
        );
        assertThat(authFail.exitCode).isEqualTo(1);
        assertThat(authFail.stderr).contains("authentication failed");

        rejectLogin = false;
        forceFailFilenames.add("err.mat");
        RunOutput backendFail = execCli(
                "--auth-url", authUrl,
                "--backend-url", backendUrl,
                matFile.toString()
        );
        assertThat(backendFail.exitCode).isEqualTo(1);
        assertThat(backendFail.stderr).contains("[FAIL] err.mat");
        assertThat(backendFail.stdout).contains("Summary: Total=1, Imported=0, Skipped=0, Failed=1");
    }

    @Test
    void helpExitsZero() {
        RunOutput help = execCli("--help");
        assertThat(help.exitCode).isZero();
        assertThat(help.stdout).contains("Usage: mat-importer");
    }

    private void handleLogin(HttpExchange exchange) throws IOException {
        if (rejectLogin) {
            sendJson(exchange, 401, Map.of("error", "Invalid credentials."));
            return;
        }
        sendJson(exchange, 200, Map.of(
                "token", "fake-system-jwt",
                "user", Map.of("id", "sys-1", "username", "system-importer", "role", "SYSTEM")
        ));
    }

    private void handleLookupUser(HttpExchange exchange) throws IOException {
        String auth = exchange.getRequestHeaders().getFirst("Authorization");
        if (!"Bearer fake-system-jwt".equals(auth)) {
            sendJson(exchange, 403, Map.of("error", "Forbidden"));
            return;
        }
        String path = exchange.getRequestURI().getPath();
        String username = path.substring(path.lastIndexOf('/') + 1);
        sendJson(exchange, 200, Map.of("id", "uid-" + username, "username", username, "role", "USER"));
    }

    private void handleExists(HttpExchange exchange) throws IOException {
        String auth = exchange.getRequestHeaders().getFirst("Authorization");
        if (!"Bearer fake-system-jwt".equals(auth)) {
            sendJson(exchange, 403, Map.of("error", "Forbidden"));
            return;
        }
        String query = exchange.getRequestURI().getQuery();
        String hash = query != null && query.startsWith("contentHash=") ? query.substring("contentHash=".length()) : "";
        boolean exists = importedHashes.contains(hash);
        if (exists) {
            sendJson(exchange, 200, Map.of(
                    "alreadyImported", true,
                    "existingMatchId", "m-existing",
                    "reason", "Hash already imported"
            ));
        } else {
            sendJson(exchange, 200, Map.of("alreadyImported", false));
        }
    }

    private void handleImport(HttpExchange exchange) throws IOException {
        String auth = exchange.getRequestHeaders().getFirst("Authorization");
        if (!"Bearer fake-system-jwt".equals(auth)) {
            sendJson(exchange, 403, Map.of("error", "Forbidden"));
            return;
        }
        postCount.incrementAndGet();
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        JsonNode req = MAPPER.readTree(body);
        String filename = req.path("filename").asText();
        String content = req.path("content").asText();
        if (forceFailFilenames.contains(filename)) {
            sendJson(exchange, 400, Map.of("error", "Bad MAT file"));
            return;
        }
        if (forceConflictFilenames.contains(filename)) {
            sendJson(exchange, 409, Map.of(
                    "status", "ALREADY_IMPORTED",
                    "existingMatchId", "m-conflict",
                    "error", "Match already exists"
            ));
            return;
        }
        String hash = MatContentHash.sha256(content);
        importedHashes.add(hash);
        synchronized (receivedImports) {
            receivedImports.add(req);
        }
        sendJson(exchange, 201, Map.of(
                "status", "IMPORTED",
                "matchId", "m-" + postCount.get(),
                "gamesImported", 1,
                "message", "Imported 1 game(s) successfully."
        ));
    }

    private static void sendJson(HttpExchange exchange, int status, Object payload) throws IOException {
        byte[] bytes = MAPPER.writeValueAsBytes(payload);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private static String sampleMat(String matchId) {
        return """
                ; [Site "BackgammonGalaxy"]
                ; [Match ID "%s"]
                ; [Player 1 "alice"]
                ; [Player 2 "daison"]

                1 point match

                 Game 1
                 alice : 0                       daison : 0
                  1) 31: 8/5 6/5
                      Wins 1 point and the match
                """.formatted(matchId);
    }

    private static RunOutput execCli(String... args) {
        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        int code = MatImporterCli.run(args, new PrintStream(outBuf, true, StandardCharsets.UTF_8),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8));
        return new RunOutput(code, outBuf.toString(StandardCharsets.UTF_8), errBuf.toString(StandardCharsets.UTF_8));
    }

    private record RunOutput(int exitCode, String stdout, String stderr) {
    }
}
