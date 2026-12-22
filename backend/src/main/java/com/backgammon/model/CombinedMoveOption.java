package com.backgammon.model;

import java.util.List;

public record CombinedMoveOption(
        int fromPoint,
        int toPoint,
        List<MoveOption> moves
) {
}
