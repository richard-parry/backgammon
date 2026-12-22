package com.backgammon.importer;

import java.nio.file.Path;

public record ImporterConfig(
        Path targetPath,
        String authUrl,
        String backendUrl,
        String systemUsername,
        String systemPassword,
        String targetUsername,
        String playerName,
        boolean recursive,
        boolean dryRun,
        boolean showHelp
) {

    public static final String DEFAULT_AUTH_URL = "http://localhost:8081";
    public static final String DEFAULT_BACKEND_URL = "http://localhost:8080";
    public static final String DEFAULT_SYSTEM_USERNAME = "system-importer";
    public static final String DEFAULT_SYSTEM_PASSWORD = "backgammon-local-dev-system-password";

    public static ImporterConfig parse(String[] args) {
        String authUrl = envOrDefault("BACKGAMMON_AUTH_URL", DEFAULT_AUTH_URL);
        String backendUrl = envOrDefault("BACKGAMMON_BACKEND_URL", DEFAULT_BACKEND_URL);
        String systemUsername = envOrDefault("AUTH_SYSTEM_USER_USERNAME", DEFAULT_SYSTEM_USERNAME);
        String systemPassword = envOrDefault("AUTH_SYSTEM_USER_PASSWORD", DEFAULT_SYSTEM_PASSWORD);
        String targetUsername = null;
        String playerName = null;
        boolean recursive = false;
        boolean dryRun = false;
        boolean showHelp = false;
        Path targetPath = null;

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            switch (arg) {
                case "-h", "--help" -> showHelp = true;
                case "-r", "--recursive" -> recursive = true;
                case "--dry-run" -> dryRun = true;
                case "--auth-url" -> authUrl = requireValue(args, ++i, arg);
                case "--backend-url" -> backendUrl = requireValue(args, ++i, arg);
                case "--system-user" -> systemUsername = requireValue(args, ++i, arg);
                case "--system-password" -> systemPassword = requireValue(args, ++i, arg);
                case "--target-user" -> targetUsername = requireValue(args, ++i, arg);
                case "--player" -> playerName = requireValue(args, ++i, arg);
                default -> {
                    if (arg.startsWith("-")) {
                        throw new IllegalArgumentException("Unknown option: " + arg);
                    }
                    if (targetPath != null) {
                        throw new IllegalArgumentException("Only one file or directory path may be specified.");
                    }
                    targetPath = Path.of(arg);
                }
            }
        }

        if (!showHelp && targetPath == null) {
            throw new IllegalArgumentException("A .mat file or directory path is required.");
        }

        return new ImporterConfig(
                targetPath,
                stripTrailingSlash(authUrl),
                stripTrailingSlash(backendUrl),
                systemUsername,
                systemPassword,
                targetUsername,
                playerName,
                recursive,
                dryRun,
                showHelp
        );
    }

    public static String usageText() {
        return """
                Usage: mat-importer [options] <file.mat | directory>

                Imports Jellyfish .mat match files into the Backgammon backend via its REST API
                authenticating as a dedicated system user.

                Options:
                  --auth-url <url>          Auth service base URL (default: env BACKGAMMON_AUTH_URL or http://localhost:8081)
                  --backend-url <url>       Backend service base URL (default: env BACKGAMMON_BACKEND_URL or http://localhost:8080)
                  --system-user <user>      System username (default: env AUTH_SYSTEM_USER_USERNAME or system-importer)
                  --system-password <pass>  System password (default: env AUTH_SYSTEM_USER_PASSWORD)
                  --target-user <username>  Assign imported matches to an existing user account
                  --player <name>           Player name in the .mat file representing the user perspective
                  -r, --recursive           Scan subdirectories for .mat files
                  --dry-run                 Check for duplicates without importing
                  -h, --help                Show this help message
                """;
    }

    private static String requireValue(String[] args, int index, String flag) {
        if (index >= args.length) {
            throw new IllegalArgumentException("Missing value for option: " + flag);
        }
        return args[index];
    }

    private static String envOrDefault(String name, String defaultValue) {
        String value = System.getenv(name);
        return (value == null || value.isBlank()) ? defaultValue : value.trim();
    }

    private static String stripTrailingSlash(String url) {
        if (url == null) {
            return "";
        }
        String result = url.trim();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }
}
