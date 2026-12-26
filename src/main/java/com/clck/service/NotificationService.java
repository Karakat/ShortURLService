package com.clck.service;

import java.io.PrintWriter;
import java.util.UUID;

/** Выводит уведомления о состоянии ссылки. */
public final class NotificationService {
    /** Поток вывода текущей консольной сессии. */
    private final PrintWriter out;

    /**
     * Создаёт службу уведомлений для консоли.
     * @param writer поток вывода
     */
    public NotificationService(final PrintWriter writer) {
        out = writer;
    }

    /**
     * Сообщает об истечении срока действия ссылки.
     * @param userId идентификатор владельца
     */
    public void notifyExpiry(final UUID userId) {
        out.println("Срок действия ссылки пользователя " + userId + " истёк");
    }

    /** Подтверждает удаление после последнего разрешённого перехода. */
    public void notifyLimitReached() {
        out.println("Лимит переходов ссылки достигнут, ссылка удалена");
    }
}
