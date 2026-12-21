package com.backgammon.model;

/**
 * Request to move a single checker.
 *
 * Conventions:
 * - Board points are 0..23 (WHITE moves 23 -> 0, BLACK moves 0 -> 23).
 * - BAR is represented by -1 as {@code fromPoint}.
 * - BEAR_OFF is represented by 24 as {@code toPoint}.
 */
public record MoveRequest(int fromPoint, int toPoint) {
    public static final int BAR = -1;
    public static final int BEAR_OFF = 24;
}
