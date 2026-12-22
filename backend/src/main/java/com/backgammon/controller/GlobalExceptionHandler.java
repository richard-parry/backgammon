package com.backgammon.controller;

import com.backgammon.logging.MatchLogger;
import com.backgammon.persistence.service.DuplicateMatImportException;
import com.backgammon.service.GameNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Pattern GAME_ID_PATTERN = Pattern.compile("/api/games/([^/]+)");

    private final MatchLogger matchLogger;

    public GlobalExceptionHandler(MatchLogger matchLogger) {
        this.matchLogger = matchLogger;
    }

    @ExceptionHandler(GameNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String, String> handleNotFound(GameNotFoundException ex, HttpServletRequest request) {
        logForRequest(request, ex);
        return Map.of("error", ex.getMessage());
    }

    @ExceptionHandler(DuplicateMatImportException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public Map<String, String> handleDuplicateImport(DuplicateMatImportException ex, HttpServletRequest request) {
        logForRequest(request, ex);
        return Map.of(
                "status", "ALREADY_IMPORTED",
                "existingMatchId", ex.getExistingMatchId() != null ? ex.getExistingMatchId() : "",
                "error", ex.getMessage() != null ? ex.getMessage() : "Match has already been imported."
        );
    }

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleBadRequest(RuntimeException ex, HttpServletRequest request) {
        logForRequest(request, ex);
        return Map.of("error", ex.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleUnreadableBody(HttpMessageNotReadableException ex, HttpServletRequest request) {
        logForRequest(request, ex);
        return Map.of("error", "Invalid request body.");
    }

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public Map<String, String> handleUnexpected(Exception ex, HttpServletRequest request) {
        logForRequest(request, ex);
        return Map.of("error", "An unexpected server error occurred.");
    }

    private void logForRequest(HttpServletRequest request, Throwable ex) {
        String uri = request != null ? request.getRequestURI() : null;
        String method = request != null ? request.getMethod() : "";
        String gameId = extractGameId(uri);
        matchLogger.logException(gameId, (method + " " + (uri != null ? uri : "")).trim(), ex);
    }

    private String extractGameId(String uri) {
        if (uri == null) {
            return null;
        }
        Matcher matcher = GAME_ID_PATTERN.matcher(uri);
        return matcher.find() ? matcher.group(1) : null;
    }
}
