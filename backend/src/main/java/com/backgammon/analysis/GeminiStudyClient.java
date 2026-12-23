package com.backgammon.analysis;

import com.backgammon.analysis.MatchStudyModels.GeminiNarrativeResult;
import com.backgammon.analysis.MatchStudyModels.GeminiStudyNarrative;
import com.backgammon.analysis.MatchStudyModels.StudyFollowUpResponse;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.genai.Client;
import com.google.genai.gaos.models.interactions.Content;
import com.google.genai.gaos.models.interactions.CreateModelInteraction;
import com.google.genai.gaos.models.interactions.CreateModelInteractionResponseFormat;
import com.google.genai.gaos.models.interactions.Interaction;
import com.google.genai.gaos.models.interactions.InteractionsInput;
import com.google.genai.gaos.models.interactions.Model;
import com.google.genai.gaos.models.interactions.ModelOutputStep;
import com.google.genai.gaos.models.interactions.ResponseFormat;
import com.google.genai.gaos.models.interactions.Step;
import com.google.genai.gaos.models.interactions.TextContent;
import com.google.genai.gaos.models.interactions.TextResponseFormat;
import com.google.genai.gaos.models.interactions.TextResponseFormatMimeType;
import com.google.genai.gaos.models.operations.CreateInteractionRequestBody;
import com.google.genai.gaos.models.operations.CreateInteractionResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Wrapper around the official Google Gen AI Java SDK (Interactions API) for
 * generating structured post-match study reports and stateful follow-up coaching Q&amp;A.
 */
@Service
public class GeminiStudyClient {

    public static final String DEFAULT_MODEL = "gemini-4-hydrogen";
    public static final List<String> AVAILABLE_MODELS = List.of("gemini-4-hydrogen", "gemini-4-neon");
    private static final Set<String> ALLOWED_MODELS = Set.of(
            "gemini-4-hydrogen",
            "gemini-4-neon",
            "gemini-4-carbon"
    );

    private static final String STUDY_REPORT_SYSTEM_INSTRUCTION = """
            You are an expert world-class Backgammon coach reviewing a single-match or multi-match study dossier evaluated by GNU Backgammon's neural network.
            Ground EVERY observation, equity number, PR delta, move notation, and leak directly in the provided GNUbg data and Jellyfish .mat transcript.
            Never invent moves, dice rolls, equity numbers, matches, or cube events that are not present in the dossier.
            When multiple matches are present, highlight what is measurably getting BETTER (improvingHighlights) and what is getting WORSE (worseningAlerts) by comparing the Earlier Half vs Recent Half metrics (PR, blunder rate, position-type avg loss, and tactical error rates).
            When referencing key moments across multiple matches, include the exact matchId, gameNumber, and turnNumber provided in the dossier.
            Write clear, encouraging, concrete, actionable coaching prose aimed at helping the player lower their PR immediately.
            Keep each moment's takeaway crisp (1-3 sentences) and tie it to a recognizable backgammon concept tag (e.g. "Blot Safety", "Prime Extension", "Home Board Strength", "Bearing Off", "Anchor Timing", "Tempo Hit", "Racing").
            """;

    private static final String FOLLOW_UP_SYSTEM_INSTRUCTION = """
            You are the same expert Backgammon coach answering a follow-up question about the Post-Match Study Report you just delivered.
            Ground your answer strictly in the match dossier and GNU Backgammon evaluations from the conversation context.
            Be concise, practical, and specific — use exact rolls, points, and equity figures when helpful. Avoid fluff.
            """;

    private final String apiKey;
    private final String defaultModel;
    private final ObjectMapper objectMapper;
    private Client client;

    public GeminiStudyClient(
            @Value("${backgammon.gemini.api-key:}") String configuredApiKey,
            @Value("${backgammon.gemini.default-model:gemini-4-hydrogen}") String configuredDefaultModel,
            ObjectMapper objectMapper
    ) {
        this.apiKey = resolveApiKey(configuredApiKey);
        this.defaultModel = (configuredDefaultModel != null && ALLOWED_MODELS.contains(configuredDefaultModel.trim()))
                ? configuredDefaultModel.trim()
                : DEFAULT_MODEL;
        this.objectMapper = objectMapper.copy()
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    private static String resolveApiKey(String configuredApiKey) {
        if (configuredApiKey != null && !configuredApiKey.isBlank()) {
            return configuredApiKey.trim();
        }
        String googleKey = System.getenv("GOOGLE_API_KEY");
        if (googleKey != null && !googleKey.isBlank()) {
            return googleKey.trim();
        }
        String legacyKey = System.getenv("GEMINI_API_KEY");
        if (legacyKey != null && !legacyKey.isBlank()) {
            return legacyKey.trim();
        }
        return "";
    }

    public boolean isConfigured() {
        return apiKey != null && !apiKey.isBlank();
    }

    public String getDefaultModel() {
        return defaultModel;
    }

    public List<String> getAvailableModels() {
        return AVAILABLE_MODELS;
    }

    public String resolveModel(String requestedModel) {
        if (requestedModel != null && ALLOWED_MODELS.contains(requestedModel.trim())) {
            return requestedModel.trim();
        }
        return defaultModel;
    }

    public GeminiNarrativeResult generateStudyNarrative(String requestedModel, String matchDossierPrompt) {
        if (!isConfigured()) {
            throw new IllegalStateException("Gemini API key is not configured.");
        }
        String resolvedModel = resolveModel(requestedModel);

        CreateModelInteractionResponseFormat format =
                CreateModelInteractionResponseFormat.of(
                        ResponseFormat.of(
                                TextResponseFormat.builder()
                                        .mimeType(TextResponseFormatMimeType.APPLICATION_JSON)
                                        .schema(buildStudyReportJsonSchema())
                                        .build()));

        CreateModelInteraction params =
                CreateModelInteraction.builder()
                        .model(Model.of(resolvedModel))
                        .systemInstruction(STUDY_REPORT_SYSTEM_INSTRUCTION)
                        .input(InteractionsInput.of(matchDossierPrompt))
                        .responseFormat(format)
                        .build();

        CreateInteractionResponse response =
                getClient().interactions.create(CreateInteractionRequestBody.of(params));
        Interaction interaction = response.interaction()
                .orElseThrow(() -> new IllegalStateException("Empty Gemini interaction response."));

        String rawText = extractOutputText(interaction);
        String json = stripCodeFences(rawText);
        if (json.isBlank()) {
            throw new IllegalStateException("Gemini returned empty JSON narrative.");
        }

        GeminiStudyNarrative narrative;
        try {
            narrative = objectMapper.readValue(json, GeminiStudyNarrative.class);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to parse Gemini study report JSON: " + ex.getMessage(), ex);
        }

        return new GeminiNarrativeResult(interaction.id().orElse(null), resolvedModel, narrative);
    }

    public StudyFollowUpResponse askFollowUp(String previousInteractionId, String question, String requestedModel) {
        if (!isConfigured()) {
            throw new IllegalStateException("Gemini API key is not configured. Set GOOGLE_API_KEY to use interactive coach Q&A.");
        }
        if (previousInteractionId == null || previousInteractionId.isBlank()) {
            throw new IllegalArgumentException("A previous study report interaction ID is required for follow-up questions.");
        }
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("Follow-up question must not be blank.");
        }
        String resolvedModel = resolveModel(requestedModel);

        CreateModelInteraction params =
                CreateModelInteraction.builder()
                        .model(Model.of(resolvedModel))
                        .previousInteractionId(previousInteractionId.trim())
                        .systemInstruction(FOLLOW_UP_SYSTEM_INSTRUCTION)
                        .input(InteractionsInput.of(question.trim()))
                        .build();

        CreateInteractionResponse response =
                getClient().interactions.create(CreateInteractionRequestBody.of(params));
        Interaction interaction = response.interaction()
                .orElseThrow(() -> new IllegalStateException("Empty Gemini follow-up response."));

        String answer = extractOutputText(interaction).trim();
        if (answer.isBlank()) {
            throw new IllegalStateException("Gemini returned an empty answer.");
        }

        return new StudyFollowUpResponse(
                interaction.id().orElse(previousInteractionId),
                answer,
                resolvedModel,
                "gemini"
        );
    }

    private synchronized Client getClient() {
        if (client == null) {
            client = Client.builder().apiKey(apiKey).build();
        }
        return client;
    }

    private static String extractOutputText(Interaction interaction) {
        String outputText = interaction.outputText().orElse("");
        if (!outputText.isBlank()) {
            return outputText;
        }
        StringBuilder sb = new StringBuilder();
        if (interaction.steps().isPresent()) {
            for (Step step : interaction.steps().get()) {
                if (step instanceof ModelOutputStep outputStep && outputStep.content().isPresent()) {
                    for (Content content : outputStep.content().get()) {
                        if (content instanceof TextContent textContent) {
                            textContent.text().ifPresent(sb::append);
                        }
                    }
                }
            }
        }
        return sb.toString();
    }

    private static String stripCodeFences(String text) {
        if (text == null) {
            return "";
        }
        String trimmed = text.trim();
        if (trimmed.startsWith("```")) {
            int firstNewline = trimmed.indexOf('\n');
            if (firstNewline >= 0) {
                trimmed = trimmed.substring(firstNewline + 1);
            }
            if (trimmed.endsWith("```")) {
                trimmed = trimmed.substring(0, trimmed.length() - 3);
            }
        }
        return trimmed.trim();
    }

    static Map<String, Object> buildStudyReportJsonSchema() {
        Map<String, Object> leakProps = new LinkedHashMap<>();
        leakProps.put("category", stringProp("Leak category (e.g. Blot Safety, Prime Management, Race, Home Board, Cube)."));
        leakProps.put("title", stringProp("Concise title of the recurring leak."));
        leakProps.put("severity", enumProp("HIGH", "MEDIUM", "LOW"));
        leakProps.put("evidence", stringProp("Specific match evidence with roll/equity numbers."));
        leakProps.put("fix", stringProp("Actionable rule of thumb to fix this leak."));
        Map<String, Object> leakItem = objectSchema(leakProps, List.of("category", "title", "severity", "evidence", "fix"));

        Map<String, Object> momentProps = new LinkedHashMap<>();
        momentProps.put("matchId", stringProp("Match ID matching the provided key moment."));
        momentProps.put("gameNumber", intProp("Game number matching the provided key moment."));
        momentProps.put("turnNumber", intProp("Turn number matching the provided key moment."));
        momentProps.put("takeaway", stringProp("Crisp 1-3 sentence coaching takeaway grounded in the equity loss and feature deltas."));
        momentProps.put("conceptTag", stringProp("Short 1-3 word backgammon concept tag."));
        Map<String, Object> momentItem = objectSchema(momentProps, List.of("gameNumber", "turnNumber", "takeaway", "conceptTag"));

        Map<String, Object> trendHighlightProps = new LinkedHashMap<>();
        trendHighlightProps.put("area", stringProp("Position type or tactical area name."));
        trendHighlightProps.put("summary", stringProp("Concise summary of why this area is improving or slipping."));
        trendHighlightProps.put("evidence", stringProp("Exact earlier vs recent metric numbers from the dossier."));
        trendHighlightProps.put("action", stringProp("Concrete next step to sustain the gain or reverse the decline."));
        Map<String, Object> trendHighlightItem = objectSchema(trendHighlightProps, List.of("area", "summary", "evidence", "action"));

        Map<String, Object> drillProps = new LinkedHashMap<>();
        drillProps.put("title", stringProp("Name of the practice drill."));
        drillProps.put("focusArea", stringProp("Skill or position type targeted."));
        drillProps.put("drillDescription", stringProp("Concrete steps to practice this skill."));
        drillProps.put("goal", stringProp("Measurable target or mental check to verify progress."));
        Map<String, Object> drillItem = objectSchema(drillProps, List.of("title", "focusArea", "drillDescription", "goal"));

        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("headline", stringProp("Punchy 1-line summary headline for this review."));
        properties.put("executiveSummary", stringProp("2-4 sentence overall coaching assessment grounded in PR, key errors, and match/range context."));
        properties.put("trendSummary", stringProp("2-4 sentence trajectory assessment comparing earlier vs recent matches (or noting single-match baseline)."));
        properties.put("improvingHighlights", arraySchema(trendHighlightItem));
        properties.put("worseningAlerts", arraySchema(trendHighlightItem));
        properties.put("strengths", arraySchema(stringProp("A specific strength shown across the selected range.")));
        properties.put("recurringLeaks", arraySchema(leakItem));
        properties.put("momentCommentary", arraySchema(momentItem));
        properties.put("cubeFeedback", stringProp("Feedback on doubling cube decisions, or a brief note if few/no cube actions occurred."));
        properties.put("studyPlan", arraySchema(drillItem));
        properties.put("nextMatchFocus", stringProp("Single highest-leverage habit to focus on in the very next match."));

        return objectSchema(properties, List.of(
                "headline",
                "executiveSummary",
                "trendSummary",
                "improvingHighlights",
                "worseningAlerts",
                "strengths",
                "recurringLeaks",
                "momentCommentary",
                "cubeFeedback",
                "studyPlan",
                "nextMatchFocus"
        ));
    }

    private static Map<String, Object> stringProp(String description) {
        Map<String, Object> prop = new LinkedHashMap<>();
        prop.put("type", "string");
        prop.put("description", description);
        return prop;
    }

    private static Map<String, Object> intProp(String description) {
        Map<String, Object> prop = new LinkedHashMap<>();
        prop.put("type", "integer");
        prop.put("description", description);
        return prop;
    }

    private static Map<String, Object> enumProp(String... values) {
        Map<String, Object> prop = new LinkedHashMap<>();
        prop.put("type", "string");
        prop.put("enum", List.of(values));
        return prop;
    }

    private static Map<String, Object> arraySchema(Map<String, Object> itemSchema) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "array");
        schema.put("items", itemSchema);
        return schema;
    }

    private static Map<String, Object> objectSchema(Map<String, Object> properties, List<String> required) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", required);
        return schema;
    }
}
