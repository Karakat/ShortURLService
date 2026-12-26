package com.clck.repository;

import com.clck.domain.ShortLink;
import com.clck.util.SessionManager;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.io.IOException;

public class InMemoryLinkRepository implements LinkRepository {
    private final Map<String, ShortLink> storage = new ConcurrentHashMap<>();
    private final SessionManager sessionManager;

    public InMemoryLinkRepository(SessionManager sessionManager) throws IOException {
        this.sessionManager = sessionManager;
        List<String> data = sessionManager.loadData();
        for (String line : data) {
            if (!line.isEmpty()) {
                String[] parts = line.split("\\|");
                ShortLink link = new ShortLink(
                        parts[0],
                        parts[1],
                        parts[2],
                        parts[3],
                        UUID.fromString(parts[4]),
                        Integer.parseInt(parts[5]),
                        Integer.parseInt(parts[6]),
                        Instant.parse(parts[7]),
                        Instant.parse(parts[8]));

                storage.put(link.shortCode(), link);
            }
        }
    }

    @Override
    public void save(ShortLink link) {
        storage.put(link.shortCode(), link);
        try {
            saveData();
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public void saveData() throws IOException {
        List<String> data = new ArrayList<>();
        for (ShortLink link : storage.values()) {
            data.add(String.join("|",
                    link.id(),
                    link.shortCode(),
                    link.shortUrl(),
                    link.originalUrl(),
                    link.ownerId().toString(),
                    String.valueOf(link.clickCount()),
                    String.valueOf(link.maxClicks()),
                    link.createdAt().toString(),
                    link.expiresAt().toString()
            ));
        }
        sessionManager.saveData(data);
    }

    @Override
    public Optional<ShortLink> findByCode(String code) {
        return Optional.ofNullable(storage.get(code));
    }

    @Override
    public void incrementClicks(String code) {
        ShortLink link = storage.get(code);
        if (link != null) {
            storage.put(code, new ShortLink(
                    link.id(),
                    link.shortCode(),
                    link.shortUrl(),
                    link.originalUrl(),
                    link.ownerId(),
                    link.clickCount() + 1,
                    link.maxClicks(),
                    link.createdAt(),
                    link.expiresAt()
            ));
            try {
                saveData();
            } catch (IOException e) {
                e.printStackTrace();
            };
        }
    }

    @Override
    public void deleteExpired() {
        boolean removed = storage.entrySet().removeIf(entry -> entry.getValue().isExpired());
        if (removed) {
            try {
                saveData();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }

    @Override
    public boolean exists(String code) {
        return storage.containsKey(code);
    }

    @Override
    public java.util.List<ShortLink> findAll() {
        return new java.util.ArrayList<>(storage.values());
    }
}