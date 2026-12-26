package com.clck.domain;

/** Лимит переходов по ссылке исчерпан. */
public final class LinkLimitReachedException extends RuntimeException {
    /**
     * Создаёт исключение с описанием причины отказа.
     * @param message причина отказа
     */
    public LinkLimitReachedException(final String message) {
        super(message);
    }
}
