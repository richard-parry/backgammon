package com.backgammon.importer;

import com.backgammon.importer.MatImportRunner.ImportSummary;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.PrintStream;

public final class MatImporterCli {

    private MatImporterCli() {
    }

    public static void main(String[] args) {
        int exitCode = run(args, System.out, System.err);
        System.exit(exitCode);
    }

    static int run(String[] args, PrintStream out, PrintStream err) {
        ImporterConfig config;
        try {
            config = ImporterConfig.parse(args);
        } catch (IllegalArgumentException ex) {
            err.println("Error: " + ex.getMessage());
            err.println();
            err.println(ImporterConfig.usageText());
            return 1;
        }

        if (config.showHelp()) {
            out.println(ImporterConfig.usageText());
            return 0;
        }

        try {
            ObjectMapper objectMapper = new ObjectMapper();
            objectMapper.registerModule(new JavaTimeModule());

            MatImportRunner runner = new MatImportRunner(config.authUrl(), config.backendUrl(), objectMapper);
            ImportSummary summary = runner.run(config, out, err);
            return summary.failed() > 0 ? 1 : 0;
        } catch (Exception ex) {
            err.println("Import failed: " + ex.getMessage());
            return 1;
        }
    }
}
