package com.backgammon.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.nio.file.Path;
import java.util.Map;

public class DataDirectoryEnvironmentPostProcessor implements EnvironmentPostProcessor {

    private static final String PROPERTY_SOURCE_NAME = "backendDataDirectoryDefaults";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String existingUrl = environment.getProperty("spring.datasource.url");
        if (existingUrl != null && !existingUrl.isBlank()) {
            return;
        }
        String configuredDataDir = environment.getProperty("backgammon.data-dir", "");
        Path dataDir = DataDirectoryResolver.resolveDataDirectory(configuredDataDir);
        String jdbcUrl = DataDirectoryResolver.buildH2JdbcUrl(dataDir);
        environment.getPropertySources().addLast(
                new MapPropertySource(PROPERTY_SOURCE_NAME, Map.of("spring.datasource.url", jdbcUrl))
        );
    }
}
