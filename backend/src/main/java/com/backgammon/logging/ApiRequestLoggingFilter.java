package com.backgammon.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class ApiRequestLoggingFilter extends OncePerRequestFilter {

    private static final Pattern GAME_ID_PATTERN = Pattern.compile("/api/games/([^/]+)");

    private final MatchLogger matchLogger;

    public ApiRequestLoggingFilter(MatchLogger matchLogger) {
        this.matchLogger = matchLogger;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return uri == null
                || !uri.startsWith("/api/")
                || uri.startsWith("/api/client-logs")
                || "OPTIONS".equalsIgnoreCase(request.getMethod());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String reqId = UUID.randomUUID().toString().substring(0, 8);
        String method = request.getMethod();
        String uri = request.getRequestURI();
        String gameId = extractGameId(uri);
        long startNanos = System.nanoTime();

        matchLogger.logHttpIn(gameId, reqId, method, uri);
        try {
            filterChain.doFilter(request, response);
        } catch (Throwable ex) {
            matchLogger.logException(gameId, reqId + " " + method + " " + uri, ex);
            throw ex;
        } finally {
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
            matchLogger.logHttpOut(gameId, reqId, method, uri, response.getStatus(), durationMs);
        }
    }

    private String extractGameId(String uri) {
        if (uri == null) {
            return null;
        }
        Matcher matcher = GAME_ID_PATTERN.matcher(uri);
        return matcher.find() ? matcher.group(1) : null;
    }
}
