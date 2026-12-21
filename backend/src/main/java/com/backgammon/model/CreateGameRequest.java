package com.backgammon.model;

public record CreateGameRequest(GameMode gameMode, CpuLevel cpuLevel, Integer matchLength) {
}
