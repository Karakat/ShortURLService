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
    /** Файл настроек в рабочем каталоге. */
    private static final String CONFIG_FILE = "config.properties";
    /** Домен по умолчанию. */
    private static final String DEFAULT_DOMAIN = "https://clck.ru";
    /** Относительный каталог данных. */
    public static final String SESSION_DIRECTORY = "sessions";
    /** Файл активной сессии. */
    public static final String SESSION_FILE = "session.txt";
    /** Файл ссылок. */
    public static final String DATA_FILE = "data.txt";
    /** Префикс временных файлов. */
    public static final String TEMP_PREFIX = "links";
    /** Расширение временных файлов. */
    public static final String TEMP_SUFFIX = ".tmp";
    /** Число полей записи ссылки. */
    public static final int FIELD_COUNT = 9;
    /** Интервал между проверками срока действия в минутах. */
    public static final int CLEANUP_MINUTES = 1;

    /** Символы короткого кода. */
    public static final String ALPHABET = "abcdefghijklmnopqrstuvwxyz"
            + "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    /** Длина короткого кода. */
    public static final int CODE_LENGTH = 6;
    /** Формат кода для проверки при вводе. */
    public static final String CODE_PATTERN = "[" + ALPHABET + "]{"
            + CODE_LENGTH + "}";
    /** Число попыток подобрать свободный код. */
    public static final int MAX_ATTEMPTS = 10;
    /** Верхняя граница номера порта. */
    public static final int MAX_PORT = 65535;
    /** Стандартный порт HTTPS. */
    public static final int HTTPS_PORT = 443;

    /** Число слов в команде с адресом и лимитом. */
    public static final int LIMIT_ARGS = 3;
    /** Число слов при изменении лимита и срока. */
    public static final int EDIT_WITH_TTL = 4;

    /** Проверяет домен, срок действия и лимит переходов. */
    public AppConfig {
        if ("clck".equals(baseDomain)) {
            baseDomain = DEFAULT_DOMAIN;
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
        Path file = Path.of(CONFIG_FILE);
        if (!Files.notExists(file)) {
            try (var reader = Files.newBufferedReader(file)) {
                props.load(reader);
            }
        }
        return new AppConfig(
                Integer.parseInt(props.getProperty(
                        "defaultTtlMinutes", "1440")),
                Integer.parseInt(props.getProperty("defaultMaxClicks", "100")),
                props.getProperty("baseDomain", DEFAULT_DOMAIN));
    }
}
