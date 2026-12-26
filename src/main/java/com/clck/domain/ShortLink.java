package com.clck.domain;

import java.time.Instant;
import java.util.UUID;

public record ShortLink(
    String id,
    String shortCode,
    String shortUrl,
    String originalUrl,
    UUID ownerId,
    int clickCount,
    int maxClicks,
    Instant createdAt,
    Instant expiresAt
) {
    public boolean isExpired() {
        return Instant.now().isAfter(expiresAt);
    }

    public boolean isLimitReached() {
        return clickCount >= maxClicks;
    }
}