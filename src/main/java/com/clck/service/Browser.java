package com.clck.service;

import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;

/** Передаёт проверенный адрес системному браузеру. */
@FunctionalInterface
public interface Browser {
    /**
     * Завершает работу, когда система приняла запрос.
     * @param destination исходный адрес HTTP или HTTPS
     */
    void open(URI destination) throws IOException;

    /**
     * Открывает адрес через системный браузер с помощью Desktop.
     * @param destination исходный адрес HTTP или HTTPS
     */
    static void browse(final URI destination) throws IOException {
        if (!Desktop.isDesktopSupported()
                || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            throw new IOException("Browser unavailable");
        }
        Desktop.getDesktop().browse(destination);
    }
}
