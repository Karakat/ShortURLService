package com.clck.cli;

import com.clck.config.AppConfig;
import com.clck.domain.ShortLink;
import com.clck.repository.InMemoryLinkRepository;
import com.clck.repository.LinkRepository;
import com.clck.service.LinkService;
import com.clck.service.NotificationService;
import com.clck.util.SessionManager;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Обрабатывает команды в рамках одной сессии. */
public final class CliHandler {
    /** Журнал ошибок текущей сессии. */
    private final PrintWriter errors;
    /** Ошибки команд и фоновой очистки влияют на код завершения. */
    private volatile boolean failed;

    CliHandler(final PrintWriter errorLog) {
        errors = errorLog;
    }

    boolean hasErrors() {
        return failed;
    }

    private void logError(final String stage, final Exception error) {
        failed = true;
        String cause = error.getCause() == null ? ""
                : " cause=" + error.getCause().getClass().getSimpleName();
        errors.println("ERROR stage=" + stage + " type="
                + error.getClass().getSimpleName() + cause);
    }

    /**
     * Загружает ссылки до начала обработки команд.
     * @param args аргументы командной строки, не используются
     */
    public static void main(final String[] args) {
        var cli = new CliHandler(new PrintWriter(System.err, true,
                StandardCharsets.UTF_8));
        cli.start();
        if (cli.hasErrors()) {
            System.exit(1);
        }
    }

    private void start() {
        PrintWriter out = new PrintWriter(System.out, true,
                StandardCharsets.UTF_8);
        try {
            AppConfig config = AppConfig.loadConfig();
            SessionManager session = new SessionManager();
            var notifications = new NotificationService(out);
            var links = new InMemoryLinkRepository(session, Clock.systemUTC(),
                    notifications::notifyRemoval);
            var service = new LinkService(links, config, notifications);
            var reader = new BufferedReader(new InputStreamReader(
                    System.in, StandardCharsets.UTF_8));
            var scheduler = Executors.newSingleThreadScheduledExecutor();
            try {
                scheduler.scheduleAtFixedRate(() -> cleanup(links, out),
                        AppConfig.CLEANUP_MINUTES, AppConfig.CLEANUP_MINUTES,
                        TimeUnit.MINUTES);
                run(reader, out, config, service, session);
            } finally {
                scheduler.shutdown();
                if (!scheduler.awaitTermination(1, TimeUnit.MINUTES)) {
                    scheduler.shutdownNow();
                    logError("shutdown", new TimeoutException());
                }
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            logError("shutdown", ex);
        } catch (IOException | RuntimeException ex) {
            logError("session", ex);
            out.println("Ошибка: " + ex.getMessage());
        }
    }

    void cleanup(final LinkRepository links, final PrintWriter out) {
        try {
            links.deleteExpired();
        } catch (RuntimeException ex) {
            logError("cleanup", ex);
            out.println("Ошибка очистки: " + ex.getMessage());
        }
    }

    void run(final BufferedReader reader, final PrintWriter out,
                    final AppConfig config, final LinkService service,
                    final SessionManager session)
            throws IOException {
        out.println("ShortURL Service. Введите help для справки.");
        out.println("Пример перехода: redirect " + config.baseDomain()
                + "/AbC123");
        while (true) {
            out.print("> ");
            out.flush();
            String line = reader.readLine();
            if (line == null || line.strip().equalsIgnoreCase("exit")) {
                return;
            }
            String[] parts = line.strip().split("\\s+");
            String command = parts[0].toLowerCase(Locale.ROOT);
            UUID owner = session.getCurrentSessionId();
            try {
                if ("create".equals(command)
                        && parts.length == AppConfig.LIMIT_ARGS) {
                    ShortLink link = service.createLink(parts[1], owner,
                            Integer.parseInt(parts[2]));
                    out.println("Создана ссылка: " + link.shortUrl());
                } else if ("redirect".equals(command) && parts.length == 2) {
                    out.println("Передано браузеру: "
                            + service.handleRedirect(parts[1]));
                } else if ("edit".equals(command)
                        && (parts.length == AppConfig.LIMIT_ARGS
                        || parts.length == AppConfig.EDIT_WITH_TTL)) {
                    Integer minutes = null;
                    if (parts.length == AppConfig.EDIT_WITH_TTL) {
                        minutes = Integer.valueOf(parts[AppConfig.LIMIT_ARGS]);
                    }
                    var updated = service.editLink(parts[1], owner,
                            Integer.parseInt(parts[2]), minutes);
                    out.println("Обновлена ссылка: " + updated.shortUrl());
                } else if ("delete".equals(command) && parts.length == 2) {
                    service.deleteLink(parts[1], owner);
                    out.println("Ссылка удалена");
                } else if ("newuser".equals(command) && parts.length == 1) {
                    out.println("Сохраните прежний UUID: " + owner);
                    session.switchUser(UUID.randomUUID());
                    out.println("Новый UUID: " + session.getCurrentSessionId());
                } else if ("login".equals(command) && parts.length == 2) {
                    session.switchUser(SessionManager.parseUuid(parts[1]));
                    out.println("Пользователь изменён");
                } else if ("whoami".equals(command) && parts.length == 1) {
                    out.println("UUID: " + owner);
                } else if ("list".equals(command) && parts.length == 1) {
                    list(service, owner, out);
                } else if ("help".equals(command) && parts.length == 1) {
                    printHelp(out);
                } else if (!command.isEmpty()) {
                    throw new IllegalArgumentException(
                            "Проверьте команду и аргументы. Справка: help");
                }
            } catch (NumberFormatException ex) {
                logError("command", ex);
                out.println("Лимит и срок задаются целыми числами.");
            } catch (IOException | RuntimeException ex) {
                logError("command", ex);
                out.println("Ошибка: " + ex.getMessage());
            }
        }
    }

    private static void printHelp(final PrintWriter out) {
        out.println("create <url> <maxClicks> - создать короткую ссылку"
                + " с лимитом переходов");
        out.println("redirect <ссылка или код> - открыть исходный адрес"
                + " в браузере");
        out.println("edit <код или ссылка> <лимит> [минуты] - изменить"
                + " общий лимит и срок от текущего момента");
        out.println("delete <код или ссылка> - удалить свою ссылку");
        out.println("whoami - показать свой UUID для входа");
        out.println("newuser - создать пользователя и перейти к нему");
        out.println("login <UUID> - войти по сохранённому UUID");
        out.println("Примеры: create https://example.org 3, edit AbC123 5 60");
        out.println("list - показать мои ссылки и число переходов");
        out.println("help - показать справку по командам");
        out.println("exit - завершить работу");
    }

    private static void list(final LinkService service, final UUID owner,
                             final PrintWriter out) {
        var owned = service.listOwned(owner);
        if (owned.isEmpty()) {
            out.println("У вас нет ссылок");
        }
        for (ShortLink link : owned) {
            out.printf("%s -> %s (%d/%d) до %s%n", link.shortUrl(),
                    link.originalUrl(), link.clickCount(), link.maxClicks(),
                    link.expiresAt());
        }
    }
}
