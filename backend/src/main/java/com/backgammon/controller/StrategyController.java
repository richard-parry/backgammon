package com.backgammon.controller;

import com.backgammon.strategy.StrategyLibrary;
import com.backgammon.strategy.StrategyModels.StrategyCatalog;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/strategies")
public class StrategyController {

    private final StrategyLibrary strategyLibrary;

    public StrategyController(StrategyLibrary strategyLibrary) {
        this.strategyLibrary = strategyLibrary;
    }

    @GetMapping
    public StrategyCatalog getStrategies() {
        return strategyLibrary.getCatalog();
    }
}
