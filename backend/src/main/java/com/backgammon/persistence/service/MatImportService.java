package com.backgammon.persistence.service;

import com.backgammon.mat.JellyfishMatParser;
import com.backgammon.mat.MatContentHasher;
import com.backgammon.mat.ParsedMatMatch;
import com.backgammon.model.Player;
import com.backgammon.persistence.dto.MatImportModels.MatImportExistsResponse;
import com.backgammon.persistence.dto.MatImportModels.MatImportRequest;
import com.backgammon.persistence.dto.MatImportModels.MatImportResponse;
import com.backgammon.persistence.entity.MatchEntity;
import com.backgammon.persistence.service.GamePersistenceWriter.DuplicateCheckMatch;
import com.backgammon.security.AuthenticatedUser;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class MatImportService {

    private final GamePersistenceWriter writer;
    private final Object importLock = new Object();

    public MatImportService(GamePersistenceWriter writer) {
        this.writer = writer;
    }

    public MatImportExistsResponse checkExists(String contentHash, String sourceSite, String externalMatchId) {
        Optional<DuplicateCheckMatch> match = writer.findDuplicateImport(contentHash, sourceSite, externalMatchId);
        return match
                .map(dup -> new MatImportExistsResponse(true, dup.existingMatchId(), dup.reason()))
                .orElseGet(() -> new MatImportExistsResponse(false, null, null));
    }

    public MatImportResponse importMat(AuthenticatedUser caller, MatImportRequest request) {
        if (request == null || request.content() == null || request.content().isBlank()) {
            throw new IllegalArgumentException("MAT file content is required.");
        }

        String rawContent = request.content();
        String contentHash = MatContentHasher.sha256(rawContent);
        ParsedMatMatch parsed = JellyfishMatParser.parse(rawContent);

        AuthenticatedUser owner = resolveOwner(caller, request);
        Player perspective = resolvePerspective(request, parsed);
        String filename = (request.filename() != null && !request.filename().isBlank())
                ? request.filename().trim()
                : null;

        MatchEntity saved;
        synchronized (importLock) {
            saved = writer.saveImportedMatch(owner, parsed, perspective, filename, contentHash, rawContent);
        }

        return new MatImportResponse(
                "IMPORTED",
                saved.getId(),
                filename,
                contentHash,
                saved.getSourceSite(),
                saved.getExternalMatchId(),
                saved.getPlayer1Name(),
                saved.getPlayer2Name(),
                saved.getMatchLength(),
                parsed.games().size(),
                saved.getStatus(),
                saved.getWhiteScore(),
                saved.getBlackScore(),
                saved.getWinner(),
                saved.getUserWon(),
                saved.getUserId(),
                saved.getUsername(),
                "Imported " + parsed.games().size() + " game(s) successfully."
        );
    }

    private static AuthenticatedUser resolveOwner(AuthenticatedUser caller, MatImportRequest request) {
        boolean hasTargetId = request.targetUserId() != null && !request.targetUserId().isBlank();
        boolean hasTargetUsername = request.targetUsername() != null && !request.targetUsername().isBlank();
        if (hasTargetId && hasTargetUsername) {
            return new AuthenticatedUser(request.targetUserId().trim(), request.targetUsername().trim(), "USER");
        }
        return caller;
    }

    private static Player resolvePerspective(MatImportRequest request, ParsedMatMatch parsed) {
        if (request.playerName() != null && !request.playerName().isBlank()) {
            String target = request.playerName().trim();
            if (parsed.player2Name() != null && parsed.player2Name().equalsIgnoreCase(target)) {
                return Player.BLACK;
            }
            if (parsed.player1Name() != null && parsed.player1Name().equalsIgnoreCase(target)) {
                return Player.WHITE;
            }
            return Player.WHITE;
        }
        if (request.targetUsername() != null && !request.targetUsername().isBlank()) {
            String targetUser = request.targetUsername().trim();
            if (parsed.player2Name() != null && parsed.player2Name().equalsIgnoreCase(targetUser)) {
                return Player.BLACK;
            }
        }
        return Player.WHITE;
    }
}
