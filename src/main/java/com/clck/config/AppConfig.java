package com.clck.config;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Домен коротких ссылок и параметры новых записей.
 * @param defaultTtlMinutes срок действия в минутах
 * @param defaultMaxClicks лимит при вводе нуля или отрицательного числа
 * @param baseDomain домен с протоколом HTTPS без слеша в конце
 */
public record AppConfig(int defaultTtlMinutes, int defaultMaxClicks,
                        String baseDomain) {
    /** Проверяет домен, срок действия и лимит переходов. */
    public AppConfig {
        if ("clck".equals(baseDomain)) {
            baseDomain = "https://clck.ru";
        }
        URI base = URI.create(baseDomain);
        if (defaultTtlMinutes <= 0 || defaultMaxClicks <= 0
                || base.getHost() == null
                || !"https".equalsIgnoreCase(base.getScheme())
                || !baseDomain.equalsIgnoreCase("https://" + base.getHost())) {
            throw new IllegalArgumentException("Invalid configuration");
        }
    }

    /**
     * Читает настройки из рабочего каталога, если файл существует.
     * @return проверенные настройки
     */
    public static AppConfig loadConfig() throws IOException {
        Properties props = new Properties();
        Path file = Path.of("config.properties");
        if (!Files.notExists(file)) {
            try (var reader = Files.newBufferedReader(file)) {
                props.load(reader);
            }
        }
        return new AppConfig(
                Integer.parseInt(props.getProperty(
                        "defaultTtlMinutes", "1440")),
                Integer.parseInt(props.getProperty("defaultMaxClicks", "100")),
                props.getProperty("baseDomain", "https://clck.ru"));
    }
}
