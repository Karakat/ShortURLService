package com.clck.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Properties;

public record AppConfig(
    int defaultTtlMinutes,
    int defaultMaxClicks,
    String baseDomain
) {
    public static AppConfig loadConfig() throws IOException {
        Properties props = new Properties();
        try (var reader = Files.newBufferedReader(Paths.get("config.properties"))) {
            props.load(reader);
        } catch (Exception e) {
            // Fallback to defaults if config.properties doesn't exist
        }
        return new AppConfig(
            Integer.parseInt(props.getProperty("defaultTtlMinutes", "1440")),
            Integer.parseInt(props.getProperty("defaultMaxClicks", "100")),
            props.getProperty("baseDomain", "clck")
        );
    }
}