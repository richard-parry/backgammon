package com.backgammon.controller;

import com.backgammon.persistence.dto.MatImportModels.MatImportExistsResponse;
import com.backgammon.persistence.dto.MatImportModels.MatImportRequest;
import com.backgammon.persistence.dto.MatImportModels.MatImportResponse;
import com.backgammon.persistence.service.MatImportService;
import com.backgammon.security.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/imports/mat")
public class MatImportController {

    private final MatImportService matImportService;

    public MatImportController(MatImportService matImportService) {
        this.matImportService = matImportService;
    }

    @GetMapping("/exists")
    public MatImportExistsResponse checkExists(
            @RequestParam(required = false) String contentHash,
            @RequestParam(required = false) String sourceSite,
            @RequestParam(required = false) String externalMatchId
    ) {
        return matImportService.checkExists(contentHash, sourceSite, externalMatchId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MatImportResponse importMat(
            @AuthenticationPrincipal AuthenticatedUser caller,
            @RequestBody MatImportRequest request
    ) {
        return matImportService.importMat(caller, request);
    }
}
