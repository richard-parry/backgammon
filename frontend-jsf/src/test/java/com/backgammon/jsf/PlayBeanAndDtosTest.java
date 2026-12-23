package com.backgammon.jsf;

import com.backgammon.jsf.bean.AuthBean;
import com.backgammon.jsf.bean.PlayBean;
import com.backgammon.jsf.client.AuthApiClient;
import com.backgammon.jsf.client.GameApiClient;
import com.backgammon.jsf.dto.AnalysisDtos.MoveAnalysisResponse;
import com.backgammon.jsf.dto.GameDtos.GameState;
import com.backgammon.jsf.dto.MatchHistoryDtos.FullMatchAnalysisResponse;
import com.backgammon.jsf.dto.StudyReportDtos.MatchStudyReportResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.assertj.core.api.Assertions.assertThat;

class PlayBeanAndDtosTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void deserializesCoreDtosCleanly() throws Exception {
        String gameJson = """
                {
                  "id": "12345678-aaaa-bbbb-cccc-1234567890ab",
                  "points": [-2,0,0,0,0,5,0,3,0,0,0,-5,5,0,0,0,-3,0,-5,0,0,0,0,2],
                  "whiteBar": 0, "blackBar": 0, "whiteBorneOff": 0, "blackBorneOff": 0,
                  "currentTurn": "WHITE", "status": "WAITING_FOR_ROLL",
                  "dice": [3,1], "remainingDice": [3,1], "legalMoves": [],
                  "gameMode": "TWO_PLAYER", "cpuLevel": "INTERMEDIATE",
                  "matchLength": 3, "whiteScore": 0, "blackScore": 0, "gameNumber": 1,
                  "cubeValue": 1, "crawfordGame": false, "canDouble": false,
                  "canUndo": false, "canConfirm": false, "matchStarted": false, "canRedoTurn": false
                }
                """;
        GameState state = mapper.readValue(gameJson, GameState.class);
        assertThat(state.getShortId()).isEqualTo("12345678");
        assertThat(state.getPoints()).hasSize(24);
        assertThat(state.getDice()).containsExactly(3, 1);

        String analysisJson = """
                {
                  "gameId": "g1", "gameNumber": 1, "turnNumber": 2, "player": "WHITE",
                  "dice": [6,1], "isMistake": true, "isBlunder": true, "isBestMove": false,
                  "equityLoss": 0.145, "blunderLevel": "BLUNDER", "blunderLabel": "Blunder",
                  "playedMove": {"rank": 4, "notation": "24/18 13/12", "isPlayed": true, "equity": -0.1},
                  "bestMove": {"rank": 1, "notation": "13/7 8/7", "isPlayed": false, "equity": 0.045}
                }
                """;
        MoveAnalysisResponse analysis = mapper.readValue(analysisJson, MoveAnalysisResponse.class);
        assertThat(analysis.isBlunder()).isTrue();
        assertThat(analysis.isMistake()).isTrue();
        assertThat(analysis.getPlayedMove().isPlayed()).isTrue();

        String studyJson = """
                {
                  "gameId": "g1", "analyzedPlayer": "WHITE", "matchesAnalyzed": 5,
                  "provider": "gemini", "model": "gemini-4-hydrogen", "interactionId": "int-1",
                  "stats": {"totalTurnsAnalyzed": 100, "bestMoveCount": 60, "blunderCount": 4, "hugeBlunderCount": 1, "estimatedPr": 9.2}
                }
                """;
        MatchStudyReportResponse study = mapper.readValue(studyJson, MatchStudyReportResponse.class);
        assertThat(study.isMultiMatch()).isTrue();
        assertThat(study.isCanAskCoach()).isTrue();
        assertThat(study.getStats().getTotalBlunders()).isEqualTo(5);

        String fullJson = """
                {
                  "matchId": "m1", "matchLength": 3, "whiteScore": 3, "blackScore": 1,
                  "userPerspective": "WHITE",
                  "games": [{"gameNumber": 1, "moves": [{"id": "e1", "kind": "CHECKER", "isBlunder": true, "isMistake": true}]}]
                }
                """;
        FullMatchAnalysisResponse full = mapper.readValue(fullJson, FullMatchAnalysisResponse.class);
        assertThat(full.getGames()).hasSize(1);
        assertThat(full.getGames().get(0).getMoves().get(0).isCheckerMove()).isTrue();
        assertThat(full.getGames().get(0).getMoves().get(0).getSeverityDotClass()).isEqualTo("ma-dot-blunder");
    }

    @Test
    void computesStartingPipCountsAccurately() throws Exception {
        AuthBean authBean = new AuthBean(new AuthApiClient("http://127.0.0.1:8081", mapper));
        PlayBean playBean = new PlayBean(authBean, new GameApiClient("http://127.0.0.1:8080", mapper));

        GameState state = mapper.readValue("""
                {
                  "id": "g1",
                  "points": [-2,0,0,0,0,5,0,3,0,0,0,-5,5,0,0,0,-3,0,-5,0,0,0,0,2],
                  "whiteBar": 0, "blackBar": 0, "whiteBorneOff": 0, "blackBorneOff": 0,
                  "currentTurn": "WHITE", "status": "WAITING_FOR_ROLL",
                  "gameMode": "TWO_PLAYER", "matchLength": 3
                }
                """, GameState.class);

        Field gameField = PlayBean.class.getDeclaredField("game");
        gameField.setAccessible(true);
        gameField.set(playBean, state);

        assertThat(playBean.getWhitePips()).isEqualTo(167);
        assertThat(playBean.getBlackPips()).isEqualTo(167);
    }
}
