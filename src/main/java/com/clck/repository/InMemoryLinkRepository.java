package com.clck.repository;

import com.clck.domain.ShortLink;
import com.clck.util.SessionManager;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Синхронизирует изменения ссылок на общем мониторе хранилища. */
public final class InMemoryLinkRepository implements LinkRepository {
    /** Число полей в строке файла. */
    private static final int FIELD_COUNT = 9;
    /** Последнее успешно сохранённое состояние. */
    private Map<String, ShortLink> storage = new LinkedHashMap<>();
    /** Доступ к файлам в рабочем каталоге. */
    private final SessionManager session;

    /** Часы для проверки срока действия при очистке. */
    private final Clock clock;

    /**
     * Загружает ссылки и проверяет срок действия по времени UTC.
     * @param manager компонент доступа к файлам сессии
     */
    public InMemoryLinkRepository(final SessionManager manager)
            throws IOException {
        this(manager, Clock.systemUTC());
    }

    /**
     * Проверяет все строки файла до первой очистки.
     * @param manager компонент доступа к файлам сессии
     * @param time часы для проверки срока действия
     */
    public InMemoryLinkRepository(final SessionManager manager,
                                  final Clock time) throws IOException {
        clock = time;
        session = manager;
        int lineNumber = 0;
        for (String line : session.loadData()) {
            lineNumber++;
            try {
                ShortLink link = parse(line);
                if (storage.putIfAbsent(link.shortCode(), link) != null) {
                    throw new IllegalArgumentException("Duplicate code "
                            + link.shortCode());
                }
            } catch (RuntimeException ex) {
                throw new IOException(session.getDataFilePath() + ": line "
                        + lineNumber + ": " + ex.getMessage(), ex);
            }
        }
        deleteExpired();
    }

    private static ShortLink parse(final String line) {
        String[] fields = line.split("\\|", -1);
        if (fields.length != FIELD_COUNT) {
            throw new IllegalArgumentException("Expected 9 fields, got "
                    + fields.length);
        }
        int index = 0;
        String id = fields[index++];
        String code = fields[index++];
        String shortUrl = fields[index++];
        String original = fields[index++];
        var owner = SessionManager.parseUuid(fields[index++]);
        int clicks = Integer.parseInt(fields[index++]);
        int limit = Integer.parseInt(fields[index++]);
        Instant created = Instant.parse(fields[index++]);
        Instant expires = Instant.parse(fields[index]);
        if (clicks < 0 || limit <= 0 || clicks > limit) {
            throw new IllegalArgumentException("Invalid click count or limit");
        }
        return new ShortLink(id, code, shortUrl, original, owner, clicks,
                limit, created, expires);
    }

    private static String format(final ShortLink link) {
        return String.join("|", link.id(), link.shortCode(), link.shortUrl(),
                link.originalUrl(), link.ownerId().toString(),
                Integer.toString(link.clickCount()),
                Integer.toString(link.maxClicks()), link.createdAt().toString(),
                link.expiresAt().toString());
    }

    private void commit(final Map<String, ShortLink> next) {
        try {
            session.saveData(next.values().stream()
                    .map(InMemoryLinkRepository::format).toList());
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot save "
                    + session.getDataFilePath() + ": " + ex.getMessage(), ex);
        }
        storage = next;
    }

    @Override
    public synchronized void save(final ShortLink link) {
        var next = new LinkedHashMap<>(storage);
        if (next.putIfAbsent(link.shortCode(), link) != null) {
            throw new IllegalArgumentException("Duplicate code");
        }
        commit(next);
    }

    @Override
    public synchronized Optional<ShortLink> findByCode(final String code) {
        return Optional.ofNullable(storage.get(code));
    }

    @Override
    public synchronized boolean incrementClicks(final String code) {
        ShortLink link = findByCode(code).orElseThrow();
        if (link.isLimitReached()) {
            throw new IllegalStateException("Click limit reached");
        }
        var next = new LinkedHashMap<>(storage);
        int clicks = link.clickCount() + 1;
        boolean limitReached = clicks == link.maxClicks();
        if (limitReached) {
            next.remove(code);
        } else {
            next.put(code, new ShortLink(link.id(), code, link.shortUrl(),
                    link.originalUrl(), link.ownerId(), clicks,
                    link.maxClicks(), link.createdAt(), link.expiresAt()));
        }
        commit(next);
        return limitReached;
    }

    @Override
    public synchronized void deleteExpired() {
        var next = new LinkedHashMap<>(storage);
        Instant now = clock.instant();
        if (next.values().removeIf(link -> link.isExpired(now)
                || link.isLimitReached())) {
            commit(next);
        }
    }

    @Override
    public synchronized boolean exists(final String code) {
        return storage.containsKey(code);
    }

    @Override
    public synchronized List<ShortLink> findAll() {
        return List.copyOf(storage.values());
    }
}
