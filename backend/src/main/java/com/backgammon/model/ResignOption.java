package com.backgammon.model;

public record ResignOption(
        int points,
        String label,
        boolean endsMatch
) {
}
