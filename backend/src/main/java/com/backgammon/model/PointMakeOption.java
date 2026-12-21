package com.backgammon.model;

import java.util.List;

public record PointMakeOption(int targetPoint, List<MoveOption> moves) {
}
