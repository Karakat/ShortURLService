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
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Обрабатывает команды в рамках одной сессии. */
public final class CliHandler {
    /** Число слов в команде создания ссылки с аргументами. */
    private static final int CREATE_LENGTH = 3;

    private CliHandler() {
    }

    /**
     * Загружает ссылки до начала обработки команд.
     * @param args аргументы командной строки, не используются
     */
    public static void main(final String[] args) {
        PrintWriter out = new PrintWriter(System.out, true,
                StandardCharsets.UTF_8);
        try {
            AppConfig config = AppConfig.loadConfig();
            SessionManager session = new SessionManager();
            var links = new InMemoryLinkRepository(session);
            var service = new LinkService(links, config,
                    new NotificationService(out));
            var reader = new BufferedReader(new InputStreamReader(
                    System.in, StandardCharsets.UTF_8));
            var scheduler = Executors.newSingleThreadScheduledExecutor();
            try {
                scheduler.scheduleAtFixedRate(() -> cleanup(links, out),
                        1, 1, TimeUnit.MINUTES);
                run(reader, out, config, links, service,
                        session.getCurrentSessionId());
            } finally {
                scheduler.shutdown();
            }
        } catch (IOException | RuntimeException ex) {
            out.println("Error: " + ex.getMessage());
        }
    }

    static void cleanup(final LinkRepository links, final PrintWriter out) {
        try {
            links.deleteExpired();
        } catch (RuntimeException ex) {
            out.println("Cleanup failed: " + ex.getMessage());
        }
    }

    static void run(final BufferedReader reader, final PrintWriter out,
                    final AppConfig config, final LinkRepository links,
                    final LinkService service, final UUID owner)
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
            try {
                if ("create".equals(command) && parts.length == CREATE_LENGTH) {
                    ShortLink link = service.createLink(parts[1], owner,
                            Integer.parseInt(parts[2]));
                    out.println("Created: " + link.shortUrl());
                } else if ("redirect".equals(command) && parts.length == 2) {
                    out.println("Sent to browser: "
                            + service.handleRedirect(parts[1]));
                } else if ("list".equals(command)) {
                    list(links, owner, out);
                } else if ("help".equals(command)) {
                    printHelp(out);
                } else if (!command.isEmpty()) {
                    out.println("Проверьте команду и аргументы. Справка: help");
                }
            } catch (NumberFormatException ex) {
                out.println("Max clicks must be an integer.");
            } catch (RuntimeException ex) {
                out.println("Error: " + ex.getMessage());
            }
        }
    }

    private static void printHelp(final PrintWriter out) {
        out.println("create <url> <maxClicks> - создать короткую ссылку"
                + " с лимитом переходов");
        out.println("redirect <ссылка или код> - открыть исходный адрес"
                + " в браузере");
        out.println("list - показать мои ссылки и число переходов");
        out.println("help - показать справку по командам");
        out.println("exit - завершить работу");
    }

    private static void list(final LinkRepository links, final UUID owner,
                             final PrintWriter out) {
        var owned = links.findAll().stream()
                .filter(link -> owner.equals(link.ownerId())).toList();
        if (owned.isEmpty()) {
            out.println("У вас нет ссылок");
        }
        for (ShortLink link : owned) {
            out.printf("%s -> %s (%d/%d)%n", link.shortUrl(),
                    link.originalUrl(), link.clickCount(), link.maxClicks());
        }
    }
}
