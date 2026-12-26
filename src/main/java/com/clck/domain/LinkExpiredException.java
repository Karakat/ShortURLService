package com.clck.domain;

/** Срок действия ссылки истёк. */
public final class LinkExpiredException extends RuntimeException {
    /**
     * Создаёт исключение с описанием причины отказа.
     * @param message причина отказа
     */
    public LinkExpiredException(final String message) {
        super(message);
    }
}
