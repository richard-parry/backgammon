package com.backgammon.jsf.client;

import com.backgammon.jsf.dto.AnalysisDtos.DoubleSuggestionResponse;
import com.backgammon.jsf.dto.AnalysisDtos.MoveAnalysisResponse;
import com.backgammon.jsf.dto.AnalysisDtos.MoveSuggestionResponse;
import com.backgammon.jsf.dto.GameDtos.GameState;
import com.backgammon.jsf.dto.GameDtos.MoveRequest;
import com.backgammon.jsf.dto.MatchHistoryDtos.AnalyzedMoveEntry;
import com.backgammon.jsf.dto.MatchHistoryDtos.FullMatchAnalysisResponse;
import com.backgammon.jsf.dto.MatchHistoryDtos.MatchHistoryPageDto;
import com.backgammon.jsf.dto.MatchHistoryDtos.MatchSummaryDto;
import com.backgammon.jsf.dto.StudyReportDtos.MatchStudyReportResponse;
import com.backgammon.jsf.dto.StudyReportDtos.StudyFollowUpResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class GameApiClient {

    private static final Pattern FILENAME_PATTERN = Pattern.compile("filename=\"?([^\";]+)\"?", Pattern.CASE_INSENSITIVE);

    private final RestClient defaultClient;
    private final RestClient longClient;
    private final ObjectMapper objectMapper;

    public GameApiClient(
            @Value("${backgammon.backend.url:http://127.0.0.1:8080}") String backendBaseUrl,
            ObjectMapper objectMapper
    ) {
        this.objectMapper = objectMapper;
        String baseUrl = backendBaseUrl.replaceAll("/+$", "");
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();

        JdkClientHttpRequestFactory defaultFactory = new JdkClientHttpRequestFactory(httpClient);
        defaultFactory.setReadTimeout(Duration.ofSeconds(45));
        this.defaultClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(defaultFactory)
                .build();

        JdkClientHttpRequestFactory longFactory = new JdkClientHttpRequestFactory(httpClient);
        longFactory.setReadTimeout(Duration.ofSeconds(300));
        this.longClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(longFactory)
                .build();
    }

    public static class MatDownload {
        private final String filename;
        private final String content;

        public MatDownload(String filename, String content) {
            this.filename = filename;
            this.content = content;
        }

        public String getFilename() {
            return filename;
        }

        public String getContent() {
            return content;
        }
    }

    public GameState createGame(String token, String gameMode, String cpuLevel, int matchLength) {
        Map<String, Object> body = Map.of(
                "gameMode", gameMode,
                "cpuLevel", cpuLevel,
                "matchLength", matchLength
        );
        return execute(() -> defaultClient.post()
                .uri("/api/games")
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(GameState.class), "Failed to create game");
    }

    public GameState getGame(String token, String gameId) {
        return execute(() -> defaultClient.get()
                .uri("/api/games/{id}", gameId)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .retrieve()
                .body(GameState.class), "Failed to load game");
    }

    public GameState updateSettings(String token, String gameId, String gameMode, String cpuLevel, Integer matchLength) {
        Map<String, Object> body = new HashMap<>();
        body.put("gameMode", gameMode);
        body.put("cpuLevel", cpuLevel);
        if (matchLength != null) {
            body.put("matchLength", matchLength);
        }
        return execute(() -> defaultClient.put()
                .uri("/api/games/{id}/settings", gameId)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(GameState.class), "Failed to update settings");
    }

    public GameState rollDice(String token, String gameId) {
        return postEmptyGame(token, "/api/games/" + gameId + "/roll", "Failed to roll dice");
    }

    public GameState makeMove(String token, String gameId, int fromPoint, int toPoint) {
        return execute(() -> defaultClient.post()
                .uri("/api/games/{id}/move", gameId)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(new MoveRequest(fromPoint, toPoint))
                .retrieve()
                .body(GameState.class), "Move failed");
    }

    public GameState makeMoveBatch(String token, String gameId, List<MoveRequest> moves) {
        return execute(() -> defaultClient.post()
                .uri("/api/games/{id}/move-batch", gameId)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("moves", moves))
                .retrieve()
                .body(GameState.class), "Move batch failed");
    }

    public GameState undoMove(String token, String gameId) {
        return postEmptyGame(token, "/api/games/" + gameId + "/undo", "Failed to undo move");
    }

    public GameState confirmTurn(String token, String gameId) {
        return postEmptyGame(token, "/api/games/" + gameId + "/confirm", "Failed to confirm turn");
    }

    public GameState redoLastTurn(String token, String gameId) {
        return postEmptyGame(token, "/api/games/" + gameId + "/redo-turn", "Failed to redo turn");
    }

    public GameState offerDouble(String token, String gameId) {
        return postEmptyGame(token, "/api/games/" + gameId + "/double", "Failed to offer double");
    }

    public GameState respondToDouble(String token, String gameId, boolean accept) {
        return execute(() -> defaultClient.post()
                .uri("/api/games/{id}/double/respond", gameId)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("accept", accept))
                .retrieve()
                .body(GameState.class), "Failed to respond to double");
    }

    public GameState startNextGame(String token, String gameId) {
        return postEmptyGame(token, "/api/games/" + gameId + "/next-game", "Failed to start next game");
    }

    public GameState executeCpuStep(String token, String gameId) {
        return postEmptyGame(token, "/api/games/" + gameId + "/cpu-step", "CPU step failed");
    }

    public GameState resetGame(String token, String gameId) {
        return postEmptyGame(token, "/api/games/" + gameId + "/reset", "Failed to reset game");
    }

    public GameState resignGame(String token, String gameId, int points) {
        return execute(() -> defaultClient.post()
                .uri("/api/games/{id}/resign", gameId)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("points", points))
                .retrieve()
                .body(GameState.class), "Failed to resign game");
    }

    public MatDownload exportMatchMat(String token, String gameId) {
        return downloadMat(token, "/api/games/" + gameId + "/export/mat", "backgammon-" + shortId(gameId) + ".mat");
    }

    public MatDownload exportHistoricalMatchMat(String token, String matchId) {
        return downloadMat(token, "/api/matches/" + matchId + "/export/mat", "backgammon-" + shortId(matchId) + ".mat");
    }

    public MoveAnalysisResponse analyzeLastTurn(String token, String gameId, double blunderThreshold, int plies, boolean includeExplanation) {
        Map<String, Object> body = Map.of(
                "blunderThreshold", blunderThreshold,
                "plies", plies,
                "includeExplanation", includeExplanation
        );
        return execute(() -> defaultClient.post()
                .uri("/api/games/{id}/analyze", gameId)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(MoveAnalysisResponse.class), "Failed to analyze move");
    }

    public MoveSuggestionResponse suggestMove(String token, String gameId, int plies) {
        return execute(() -> defaultClient.post()
                .uri("/api/games/{id}/suggest", gameId)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("plies", plies))
                .retrieve()
                .body(MoveSuggestionResponse.class), "Failed to calculate suggestion");
    }

    public DoubleSuggestionResponse suggestDoubleResponse(String token, String gameId) {
        return execute(() -> defaultClient.post()
                .uri("/api/games/{id}/suggest-double", gameId)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .retrieve()
                .body(DoubleSuggestionResponse.class), "Failed to calculate double hints");
    }

    public MatchStudyReportResponse generateStudyReport(
            String token, String gameId, String player, String model,
            double blunderThreshold, String scope, String fromDate
    ) {
        Map<String, Object> body = new HashMap<>();
        body.put("player", player);
        body.put("model", model);
        body.put("blunderThreshold", blunderThreshold);
        body.put("scope", scope);
        if ("FROM_DATE".equals(scope) && fromDate != null && !fromDate.isBlank()) {
            body.put("fromDate", fromDate);
        }
        return execute(() -> longClient.post()
                .uri("/api/games/{id}/study-report", gameId)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(MatchStudyReportResponse.class), "Failed to generate Study Report");
    }

    public StudyFollowUpResponse askStudyReportFollowUp(String token, String gameId, String interactionId, String question, String model) {
        Map<String, Object> body = Map.of(
                "interactionId", interactionId,
                "question", question,
                "model", model
        );
        return execute(() -> longClient.post()
                .uri("/api/games/{id}/study-report/ask", gameId)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(StudyFollowUpResponse.class), "Failed to get coach response");
    }

    public MatchHistoryPageDto listMatchHistoryPage(
            String token, int page, int size, Integer matchLength, Boolean starred, String source, boolean hasMoves
    ) {
        UriComponentsBuilder uri = UriComponentsBuilder.fromPath("/api/matches/page")
                .queryParam("page", page)
                .queryParam("size", size)
                .queryParam("hasMoves", hasMoves);
        if (matchLength != null) {
            uri.queryParam("matchLength", matchLength);
        }
        if (starred != null) {
            uri.queryParam("starred", starred);
        }
        if (source != null && !source.isBlank() && !"ALL".equals(source)) {
            uri.queryParam("source", source);
        }
        String path = uri.toUriString();
        return execute(() -> defaultClient.get()
                .uri(path)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .retrieve()
                .body(MatchHistoryPageDto.class), "Failed to load match history");
    }

    public MatchSummaryDto toggleMatchStar(String token, String matchId) {
        return execute(() -> defaultClient.patch()
                .uri("/api/matches/{matchId}/star", matchId)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of())
                .retrieve()
                .body(MatchSummaryDto.class), "Failed to update star status");
    }

    public FullMatchAnalysisResponse getFullMatchAnalysis(String token, String matchId, int plies) {
        return execute(() -> longClient.get()
                .uri(uriBuilder -> uriBuilder.path("/api/matches/{matchId}/analysis")
                        .queryParam("plies", plies)
                        .build(matchId))
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .retrieve()
                .body(FullMatchAnalysisResponse.class), "Failed to analyze match");
    }

    public AnalyzedMoveEntry getMatchTurnDetail(
            String token, String matchId, int gameNumber, int eventIndex, int plies, boolean includeExplanation
    ) {
        return execute(() -> defaultClient.get()
                .uri(uriBuilder -> uriBuilder.path("/api/matches/{matchId}/analysis/turn")
                        .queryParam("gameNumber", gameNumber)
                        .queryParam("eventIndex", eventIndex)
                        .queryParam("plies", plies)
                        .queryParam("includeExplanation", includeExplanation)
                        .build(matchId))
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .retrieve()
                .body(AnalyzedMoveEntry.class), "Failed to load turn detail");
    }

    private GameState postEmptyGame(String token, String uri, String fallbackError) {
        return execute(() -> defaultClient.post()
                .uri(uri)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .retrieve()
                .body(GameState.class), fallbackError);
    }

    private MatDownload downloadMat(String token, String uri, String defaultFilename) {
        return execute(() -> {
            ResponseEntity<String> entity = defaultClient.get()
                    .uri(uri)
                    .header(HttpHeaders.AUTHORIZATION, bearer(token))
                    .retrieve()
                    .toEntity(String.class);
            String filename = defaultFilename;
            String disposition = entity.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION);
            if (disposition != null) {
                Matcher m = FILENAME_PATTERN.matcher(disposition);
                if (m.find()) {
                    filename = m.group(1);
                }
            }
            return new MatDownload(filename, entity.getBody() != null ? entity.getBody() : "");
        }, "Failed to export .mat file");
    }

    private <T> T execute(java.util.function.Supplier<T> call, String fallback) {
        try {
            return call.get();
        } catch (RestClientResponseException ex) {
            throw translateResponseException(ex, fallback);
        } catch (RestClientException ex) {
            throw new ApiClientException(fallback + ": " + ex.getMessage(), 0, ex);
        }
    }

    private ApiClientException translateResponseException(RestClientResponseException ex, String fallback) {
        String message = fallback + " (" + ex.getStatusCode().value() + ")";
        String body = ex.getResponseBodyAsString();
        if (body != null && !body.isBlank()) {
            try {
                JsonNode node = objectMapper.readTree(body);
                if (node.hasNonNull("error")) {
                    message = node.get("error").asText();
                } else {
                    message = body.length() > 200 ? body.substring(0, 200) : body;
                }
            } catch (Exception ignored) {
                message = body.length() > 200 ? body.substring(0, 200) : body;
            }
        }
        return new ApiClientException(message, ex.getStatusCode().value(), ex);
    }

    private static String bearer(String token) {
        return "Bearer " + (token != null ? token : "");
    }

    private static String shortId(String id) {
        return id != null && id.length() > 8 ? id.substring(0, 8) : (id != null ? id : "match");
    }
}
