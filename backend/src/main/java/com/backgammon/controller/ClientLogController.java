package com.backgammon.controller;

import com.backgammon.logging.MatchLogger;
import com.backgammon.model.ClientErrorReport;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/client-logs")
public class ClientLogController {

    private final MatchLogger matchLogger;

    public ClientLogController(MatchLogger matchLogger) {
        this.matchLogger = matchLogger;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logClientError(@RequestBody ClientErrorReport report) {
        matchLogger.logClientError(report);
    }
}
