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
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;

/** Создаёт короткие ссылки и учитывает успешные переходы. */
public final class LinkService {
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
            for (int attempt = 0; attempt < AppConfig.MAX_ATTEMPTS;
                    attempt++) {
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
        throw new IllegalStateException("Нет свободного кода после "
                + AppConfig.MAX_ATTEMPTS + " попыток");
    }

    private String parseCode(final String input) {
        if (input.matches(AppConfig.CODE_PATTERN)) {
            return input;
        }
        URI uri = URI.create(input);
        String host = URI.create(config.baseDomain()).getHost();
        String authority = uri.getRawAuthority();
        if (!"https".equalsIgnoreCase(uri.getScheme())
                || !(host.equalsIgnoreCase(authority)
                || (host + ":" + AppConfig.HTTPS_PORT)
                .equalsIgnoreCase(authority))
                || uri.getRawQuery() != null || uri.getRawFragment() != null
                || !uri.getRawPath().matches("/" + AppConfig.CODE_PATTERN)) {
            throw new IllegalArgumentException("Ожидается "
                    + config.baseDomain() + "/AbC123 или код из "
                    + AppConfig.CODE_LENGTH + " символов");
        }
        return uri.getRawPath().substring(1);
    }

    private static URI destination(final String url) {
        boolean bareHost = url.toLowerCase(Locale.ROOT).startsWith("www.");
        URI uri = URI.create(bareHost ? "https://" + url : url);
        boolean http = "http".equalsIgnoreCase(uri.getScheme())
                || "https".equalsIgnoreCase(uri.getScheme());
        if (!http || uri.getHost() == null || uri.getRawUserInfo() != null
                || "www.".equalsIgnoreCase(uri.getHost())
                || uri.getPort() == 0 || uri.getPort() > AppConfig.MAX_PORT
                || uri.getRawAuthority().endsWith(":")) {
            throw new IllegalArgumentException("Проверьте адрес HTTP(S),"
                    + " имя хоста и порт (1–" + AppConfig.MAX_PORT + ")");
        }
        return uri;
    }

    /**
     * Возвращает действующие ссылки пользователя.
     * @param owner идентификатор сессии
     * @return список ссылок владельца
     */
    public List<ShortLink> listOwned(final UUID owner) {
        Instant now = clock.instant();
        return repository.findAll().stream()
                .filter(link -> owner.equals(link.ownerId()))
                .filter(link -> !link.isExpired(now) && !link.isLimitReached())
                .toList();
    }

    private ShortLink activeLink(final String code) {
        ShortLink link = repository.findByCode(code).orElseThrow(
                () -> new LinkNotFoundException("Код не найден: " + code));
        if (link.isExpired(clock.instant())) {
            notifier.notifyExpiry(link);
            throw new LinkExpiredException("Срок действия истёк");
        }
        if (link.isLimitReached()) {
            throw new LinkLimitReachedException("Лимит исчерпан");
        }
        return link;
    }

    private ShortLink ownedLink(final String input, final UUID owner) {
        ShortLink link = activeLink(parseCode(input));
        if (!link.ownerId().equals(owner)) {
            throw new SecurityException("Доступ только для владельца");
        }
        return link;
    }

    /**
     * Изменяет общий лимит и при необходимости срок действия.
     * @param input короткая ссылка или код
     * @param owner идентификатор сессии
     * @param limit новый лимит с учётом прошлых переходов
     * @param minutes срок от момента правки или null для сохранения срока
     * @return обновлённая ссылка
     */
    public ShortLink editLink(final String input, final UUID owner,
            final int limit, final Integer minutes) {
        synchronized (repository) {
            ShortLink link = ownedLink(input, owner);
            if (limit <= link.clickCount()) {
                throw new IllegalArgumentException("Лимит должен превышать "
                        + "число переходов: " + link.clickCount());
            }
            Instant expires = link.expiresAt();
            if (minutes != null) {
                if (minutes <= 0) {
                    throw new IllegalArgumentException("Срок должен быть > 0");
                }
                expires = clock.instant().plus(Duration.ofMinutes(minutes));
            }
            var updated = new ShortLink(link.id(), link.shortCode(),
                    link.shortUrl(), link.originalUrl(), owner,
                    link.clickCount(), limit, link.createdAt(), expires);
            repository.update(updated);
            return updated;
        }
    }

    /**
     * Удаляет ссылку по запросу владельца.
     * @param input короткая ссылка или код
     * @param owner идентификатор сессии
     */
    public void deleteLink(final String input, final UUID owner) {
        synchronized (repository) {
            repository.delete(ownedLink(input, owner));
        }
    }

    /**
     * Блокирует очистку на время проверки и учёта перехода.
     * @param input короткая ссылка или её код
     * @return адрес, переданный браузеру
     */
    public String handleRedirect(final String input) {
        String code = parseCode(input);
        synchronized (repository) {
            ShortLink link = activeLink(code);
            URI target = destination(link.originalUrl());
            boolean removed = repository.incrementClicks(code);
            try {
                browser.open(target);
            } catch (IOException | RuntimeException ex) {
                try {
                    if (removed) {
                        repository.save(link);
                    } else {
                        repository.update(link);
                    }
                } catch (RuntimeException failure) {
                    failure.addSuppressed(ex);
                    throw new IllegalStateException("Браузер недоступен, "
                            + "не удалось отменить списание перехода: "
                            + failure.getMessage(), failure);
                }
                throw new IllegalStateException("Ошибка браузера: "
                        + ex.getMessage() + ". Откройте вручную: "
                        + target, ex);
            }
            if (removed) {
                notifier.notifyLimitReached(link);
            }
            return target.toString();
        }
    }
}
