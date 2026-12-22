package com.backgammon.persistence.service;

public class DuplicateMatImportException extends RuntimeException {

    private final String existingMatchId;

    public DuplicateMatImportException(String existingMatchId, String message) {
        super(message);
        this.existingMatchId = existingMatchId;
    }

    public String getExistingMatchId() {
        return existingMatchId;
    }
}
