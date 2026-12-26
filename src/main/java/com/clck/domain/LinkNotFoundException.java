package com.clck.domain;

/** Ссылка с указанным кодом не найдена. */
public final class LinkNotFoundException extends RuntimeException {
    /**
     * Создаёт исключение с описанием причины отказа.
     * @param message причина отказа
     */
    public LinkNotFoundException(final String message) {
        super(message);
    }
}
