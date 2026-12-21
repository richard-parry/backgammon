package com.backgammon.model;

import java.util.List;

public record MoveBatchRequest(List<MoveRequest> moves) {
}
