package com.clck;

import com.clck.cli.CliHandler;

/** Точка входа в консольное приложение. */
public final class Main {
    private Main() {
    }

    /**
     * Запускает интерактивную сессию.
     * @param args аргументы командной строки, не используются
     */
    public static void main(final String[] args) {
        CliHandler.main(args);
    }
}
