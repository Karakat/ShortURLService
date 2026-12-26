package com.clck.service;

import com.clck.domain.ShortLink;
import java.io.PrintWriter;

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
     * Сообщает причину удаления при очистке.
     * @param link удалённая запись
     */
    public void notifyRemoval(final ShortLink link) {
        if (link.isLimitReached()) {
            notifyLimitReached(link);
        } else {
            notifyExpiry(link);
        }
    }

    /**
     * Сообщает об истечении срока действия.
     * @param link просроченная ссылка
     */
    public void notifyExpiry(final ShortLink link) {
        out.println("Срок действия ссылки " + link.shortCode() + " истёк");
    }

    /**
     * Подтверждает удаление после последнего перехода.
     * @param link удалённая ссылка
     */
    public void notifyLimitReached(final ShortLink link) {
        out.println(link.shortCode() + ": Лимит переходов ссылки достигнут,"
                + " ссылка удалена");
    }
}
