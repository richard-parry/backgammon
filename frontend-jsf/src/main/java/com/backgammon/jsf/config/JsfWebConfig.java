package com.backgammon.jsf.config;

import com.backgammon.jsf.bean.AuthBean;
import com.backgammon.jsf.bean.PlayBean;
import com.backgammon.jsf.client.GameApiClient;
import com.backgammon.jsf.client.GameApiClient.MatDownload;
import com.backgammon.jsf.dto.StudyReportDtos.MatchStudyReportResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.nio.charset.StandardCharsets;

@Controller
public class JsfWebConfig {

    private final AuthBean authBean;
    private final PlayBean playBean;
    private final GameApiClient gameApiClient;

    public JsfWebConfig(AuthBean authBean, PlayBean playBean, GameApiClient gameApiClient) {
        this.authBean = authBean;
        this.playBean = playBean;
        this.gameApiClient = gameApiClient;
    }

    @GetMapping("/")
    public String rootRedirect() {
        return "redirect:/play.xhtml";
    }

    @GetMapping("/downloads/game/{id}/mat")
    public ResponseEntity<byte[]> downloadGameMat(@PathVariable String id) {
        if (!authBean.isAuthenticated()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        MatDownload export = gameApiClient.exportMatchMat(authBean.getJwtToken(), id);
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "plain", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + export.getFilename() + "\"")
                .body(export.getContent().getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping("/downloads/match/{id}/mat")
    public ResponseEntity<byte[]> downloadHistoricalMatchMat(@PathVariable String id) {
        if (!authBean.isAuthenticated()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        MatDownload export = gameApiClient.exportHistoricalMatchMat(authBean.getJwtToken(), id);
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "plain", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + export.getFilename() + "\"")
                .body(export.getContent().getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping("/downloads/study-report.md")
    public ResponseEntity<byte[]> downloadStudyReportMarkdown() {
        if (!authBean.isAuthenticated()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        MatchStudyReportResponse report = playBean.getStudyReport();
        if (report == null) {
            return ResponseEntity.notFound().build();
        }
        String markdown = playBean.buildStudyReportMarkdown();
        String scopeSlug = report.getScope() != null ? report.getScope().toLowerCase() : "report";
        String playerSlug = report.getAnalyzedPlayer() != null ? report.getAnalyzedPlayer().toLowerCase() : "white";
        String filename = "study-report-" + scopeSlug + "-" + playerSlug + ".md";
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "markdown", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .body(markdown.getBytes(StandardCharsets.UTF_8));
    }
}
