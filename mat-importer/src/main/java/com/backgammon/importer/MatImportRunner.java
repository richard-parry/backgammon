package com.backgammon.importer;

import com.backgammon.importer.BackendImportClient.ExistsCheckResult;
import com.backgammon.importer.BackendImportClient.ImportOutcome;
import com.backgammon.importer.BackendImportClient.ImportStatus;
import com.backgammon.importer.SystemAuthClient.TargetUser;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

public class MatImportRunner {

    private final SystemAuthClient authClient;
    private final BackendImportClient backendClient;

    public MatImportRunner(String authUrl, String backendUrl, ObjectMapper objectMapper) {
        this.authClient = new SystemAuthClient(authUrl, objectMapper);
        this.backendClient = new BackendImportClient(backendUrl, objectMapper);
    }

    public ImportSummary run(ImporterConfig config, PrintStream out, PrintStream err)
            throws IOException, InterruptedException {
        List<Path> files = resolveMatFiles(config.targetPath(), config.recursive());
        if (files.isEmpty()) {
            out.println("No .mat files found at: " + config.targetPath());
            return new ImportSummary(0, 0, 0, 0);
        }

        out.println("Authenticating as system user '" + config.systemUsername() + "' at " + config.authUrl() + "...");
        String token = authClient.login(config.systemUsername(), config.systemPassword());

        TargetUser targetUser = null;
        if (config.targetUsername() != null && !config.targetUsername().isBlank()) {
            targetUser = authClient.lookupUser(token, config.targetUsername());
            out.println("Assigning imported matches to user '" + targetUser.username() + "' (" + targetUser.id() + ").");
        }

        int imported = 0;
        int skipped = 0;
        int failed = 0;

        for (Path file : files) {
            String filename = file.getFileName().toString();
            try {
                String content = Files.readString(file, StandardCharsets.UTF_8);
                String contentHash = MatContentHash.sha256(content);

                ExistsCheckResult exists = backendClient.checkExists(token, contentHash);
                if (exists.alreadyImported()) {
                    skipped++;
                    out.println("[SKIP] " + filename + " - already imported (matchId=" + exists.existingMatchId() + "): " + exists.reason());
                    continue;
                }

                if (config.dryRun()) {
                    out.println("[DRY-RUN] " + filename + " - would import (hash=" + contentHash.substring(0, 12) + "...)");
                    continue;
                }

                ImportOutcome outcome = backendClient.importFile(
                        token,
                        filename,
                        content,
                        config.playerName(),
                        targetUser
                );
                if (outcome.status() == ImportStatus.IMPORTED) {
                    imported++;
                    out.println("[IMPORTED] " + filename + " -> matchId=" + outcome.matchId() + " (" + outcome.gamesImported() + " game(s))");
                } else if (outcome.status() == ImportStatus.SKIPPED_DUPLICATE) {
                    skipped++;
                    out.println("[SKIP] " + filename + " - already imported (matchId=" + outcome.matchId() + "): " + outcome.message());
                } else {
                    failed++;
                    err.println("[FAIL] " + filename + " - " + outcome.message());
                }
            } catch (Exception ex) {
                failed++;
                err.println("[FAIL] " + filename + " - " + ex.getMessage());
            }
        }

        out.printf(Locale.ROOT, "Summary: Total=%d, Imported=%d, Skipped=%d, Failed=%d%n",
                files.size(), imported, skipped, failed);
        return new ImportSummary(files.size(), imported, skipped, failed);
    }

    public static List<Path> resolveMatFiles(Path targetPath, boolean recursive) throws IOException {
        if (targetPath == null || !Files.exists(targetPath)) {
            throw new IllegalArgumentException("Path does not exist: " + targetPath);
        }
        if (Files.isRegularFile(targetPath)) {
            return List.of(targetPath);
        }
        if (!Files.isDirectory(targetPath)) {
            throw new IllegalArgumentException("Path is neither a regular file nor a directory: " + targetPath);
        }

        int maxDepth = recursive ? Integer.MAX_VALUE : 1;
        try (Stream<Path> stream = Files.walk(targetPath, maxDepth)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".mat"))
                    .sorted(Comparator.comparing(p -> p.toAbsolutePath().normalize().toString(), String.CASE_INSENSITIVE_ORDER))
                    .toList();
        }
    }

    public record ImportSummary(int total, int imported, int skipped, int failed) {
    }
}
