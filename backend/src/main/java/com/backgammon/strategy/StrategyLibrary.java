package com.backgammon.strategy;

import com.backgammon.model.CpuLevel;
import com.backgammon.strategy.StrategyModels.GamePlanDefinition;
import com.backgammon.strategy.StrategyModels.LevelProfile;
import com.backgammon.strategy.StrategyModels.OpeningEntry;
import com.backgammon.strategy.StrategyModels.StrategyCatalog;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;

@Component
public class StrategyLibrary {

    private static final String STRATEGY_RESOURCE_PATH = "strategies/backgammon-strategies.json";

    private final StrategyCatalog catalog;

    public StrategyLibrary(ObjectMapper objectMapper) {
        this.catalog = loadCatalog(objectMapper);
    }

    private StrategyCatalog loadCatalog(ObjectMapper objectMapper) {
        ClassPathResource resource = new ClassPathResource(STRATEGY_RESOURCE_PATH);
        try (InputStream is = resource.getInputStream()) {
            StrategyCatalog loaded = objectMapper.readValue(is, StrategyCatalog.class);
            if (loaded == null
                    || loaded.openingBook() == null
                    || loaded.gamePlans() == null
                    || loaded.levels() == null) {
                throw new IllegalStateException("Invalid strategy catalog in " + STRATEGY_RESOURCE_PATH);
            }
            return loaded;
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to load backgammon strategies from " + STRATEGY_RESOURCE_PATH, ex);
        }
    }

    public StrategyCatalog getCatalog() {
        return catalog;
    }

    public Optional<OpeningEntry> getOpeningEntry(int die1, int die2) {
        return Optional.ofNullable(catalog.openingBook().get(openingKey(die1, die2)));
    }

    public static String openingKey(int die1, int die2) {
        return Math.max(die1, die2) + "-" + Math.min(die1, die2);
    }

    public GamePlanDefinition getGamePlan(String planKey) {
        GamePlanDefinition plan = catalog.gamePlans().get(planKey);
        if (plan == null) {
            throw new IllegalStateException("Unknown game plan: " + planKey);
        }
        return plan;
    }

    public LevelProfile getLevelProfile(CpuLevel level) {
        LevelProfile profile = catalog.levels().get(level.name());
        if (profile == null) {
            throw new IllegalStateException("Unknown CPU level profile: " + level);
        }
        return profile;
    }
}
