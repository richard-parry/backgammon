package com.backgammon.model;

public record GameSettingsRequest(GameMode gameMode, CpuLevel cpuLevel, Integer matchLength) {
}
