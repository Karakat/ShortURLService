package com.clck.service;

import com.clck.config.AppConfig;
import com.clck.domain.LinkExpiredException;
import com.clck.domain.LinkLimitReachedException;
import com.clck.domain.LinkNotFoundException;
import com.clck.domain.ShortLink;
import com.clck.repository.LinkRepository;
import com.clck.util.CodeGenerator;
import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;

/** Создаёт короткие ссылки и учитывает успешные переходы. */
public final class LinkService {
    /** Формат кода с учётом регистра. */
    private static final String CODE = "[a-zA-Z0-9]{6}";
    /** Максимальное число попыток подобрать свободный код. */
    private static final int MAX_ATTEMPTS = 10;
    /** Общее хранилище для переходов и фоновой очистки. */
    private final LinkRepository repository;
    /** Настройки новых ссылок. */
    private final AppConfig config;
    /** Уведомления об истечении срока и исчерпании лимита. */
    private final NotificationService notifier;
    /** Компонент открытия исходного адреса. */
    private final Browser browser;
    /** Часы для создания ссылок и проверки срока действия. */
    private final Clock clock;
    /** Генератор кодов для проверки на уникальность. */
    private final Supplier<String> codes;

    /**
     * Использует системный браузер.
     * @param links общее хранилище ссылок
     * @param settings настройки новых ссылок и домена
     * @param notifications служба уведомлений о сроке и лимите
     */
    public LinkService(final LinkRepository links, final AppConfig settings,
                       final NotificationService notifications) {
        this(links, settings, notifications, Browser::browse);
    }

    /**
     * Принимает компонент для открытия адресов в браузере.
     * @param links общее хранилище ссылок
     * @param settings настройки новых ссылок и домена
     * @param notifications служба уведомлений о сроке и лимите
     * @param opener компонент открытия адреса в браузере
     */
    public LinkService(final LinkRepository links, final AppConfig settings,
                       final NotificationService notifications,
                       final Browser opener) {
        this(links, settings, notifications, opener, Clock.systemUTC(),
                CodeGenerator::generateUniqueCode);
    }

    /**
     * Позволяет подменить часы и генератор кодов.
     * @param links общее хранилище ссылок
     * @param settings настройки новых ссылок и домена
     * @param notifications служба уведомлений о сроке и лимите
     * @param opener компонент открытия адреса в браузере
     * @param time часы для проверки срока действия
     * @param generator генератор коротких кодов
     */
    public LinkService(final LinkRepository links, final AppConfig settings,
                       final NotificationService notifications,
                       final Browser opener, final Clock time,
                       final Supplier<String> generator) {
        clock = time;
        codes = generator;
        repository = links;
        config = settings;
        notifier = notifications;
        browser = opener;
    }

    /**
     * Создаёт и сохраняет ссылку для текущей сессии.
     * @param url полный адрес HTTP(S) или адрес с префиксом www.
     * @param owner идентификатор текущей сессии
     * @param maxClicks максимальное число переходов
     * @return сохранённая ссылка
     */
    public ShortLink createLink(final String url, final UUID owner,
                                final int maxClicks) {
        String originalUrl = destination(url).toString();
        int limit = maxClicks > 0 ? maxClicks : config.defaultMaxClicks();
        Duration ttl = Duration.ofMinutes(config.defaultTtlMinutes());
        synchronized (repository) {
            for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
                String code = codes.get();
                if (!repository.exists(code)) {
                    Instant now = clock.instant();
                    ShortLink link = new ShortLink(UUID.randomUUID().toString(),
                            code, config.baseDomain() + "/" + code,
                            originalUrl, owner, 0, limit, now, now.plus(ttl));
                    repository.save(link);
                    return link;
                }
            }
        }
        throw new IllegalStateException("No free code after "
                + MAX_ATTEMPTS + " attempts");
    }

    private String parseCode(final String input) {
        if (input.matches(CODE)) {
            return input;
        }
        URI uri = URI.create(input);
        String host = URI.create(config.baseDomain()).getHost();
        String authority = uri.getRawAuthority();
        if (!"https".equalsIgnoreCase(uri.getScheme())
                || !(host.equalsIgnoreCase(authority)
                || (host + ":443").equalsIgnoreCase(authority))
                || uri.getRawQuery() != null || uri.getRawFragment() != null
                || !uri.getRawPath().matches("/" + CODE)) {
            throw new IllegalArgumentException("Expected "
                    + config.baseDomain() + "/AbC123 or a six-character code");
        }
        return uri.getRawPath().substring(1);
    }

    private static URI destination(final String url) {
        boolean bareHost = url.toLowerCase(Locale.ROOT).startsWith("www.");
        URI uri = URI.create(bareHost ? "https://" + url : url);
        boolean http = "http".equalsIgnoreCase(uri.getScheme())
                || "https".equalsIgnoreCase(uri.getScheme());
        boolean invalidWww = bareHost && (uri.getRawUserInfo() != null
                || "www.".equalsIgnoreCase(uri.getHost()));
        if (!http || uri.getHost() == null || invalidWww) {
            throw new IllegalArgumentException("Invalid HTTP(S) URL or host");
        }
        return uri;
    }

    /**
     * Блокирует очистку на время проверки и учёта перехода.
     * @param input короткая ссылка или её код
     * @return адрес, переданный браузеру
     */
    public String handleRedirect(final String input) {
        String code = parseCode(input);
        synchronized (repository) {
            ShortLink link = repository.findByCode(code).orElseThrow(
                    () -> new LinkNotFoundException("Unknown code " + code));
            if (link.isExpired(clock.instant())) {
                notifier.notifyExpiry(link.ownerId());
                throw new LinkExpiredException("Link expired");
            }
            if (link.isLimitReached()) {
                throw new LinkLimitReachedException("Click limit reached");
            }
            URI target = destination(link.originalUrl());
            try {
                browser.open(target);
            } catch (IOException | RuntimeException ex) {
                throw new IllegalStateException("Browser error: "
                        + ex.getMessage() + ". Open manually: " + target, ex);
            }
            boolean removed;
            try {
                removed = repository.incrementClicks(code);
            } catch (RuntimeException ex) {
                throw new IllegalStateException("Sent to browser, but click "
                        + "was not saved: " + ex.getMessage(), ex);
            }
            if (removed) {
                notifier.notifyLimitReached();
            }
            return target.toString();
        }
    }
}
