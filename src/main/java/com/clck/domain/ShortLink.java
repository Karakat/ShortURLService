package com.clck.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Неизменяемая запись о ссылке и сроке её действия.
 * @param id уникальный идентификатор записи
 * @param shortCode код для поиска с учётом регистра
 * @param shortUrl короткий адрес на момент создания
 * @param originalUrl исходный адрес для открытия в браузере
 * @param ownerId идентификатор сессии владельца
 * @param clickCount число учтённых переходов
 * @param maxClicks максимальное число переходов
 * @param createdAt время создания
 * @param expiresAt момент, с которого ссылка недействительна
 */
public record ShortLink(
        String id,
        String shortCode,
        String shortUrl,
        String originalUrl,
        UUID ownerId,
        int clickCount,
        int maxClicks,
        Instant createdAt,
        Instant expiresAt) {
    /**
     * Ссылка недействительна с момента истечения срока.
     * @param now момент проверки
     * @return true, если срок действия истёк
     */
    public boolean isExpired(final Instant now) {
        return !now.isBefore(expiresAt);
    }

    /**
     * Проверяет, остались ли доступные переходы.
     * @return true, если лимит исчерпан
     */
    public boolean isLimitReached() {
        return clickCount >= maxClicks;
    }
}
