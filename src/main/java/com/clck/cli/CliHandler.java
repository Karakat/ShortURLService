package com.clck.cli;

import com.clck.config.AppConfig;
import com.clck.domain.ShortLink;
import com.clck.repository.InMemoryLinkRepository;
import com.clck.service.LinkService;
import com.clck.service.NotificationService;
import com.clck.util.SessionManager;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class CliHandler {
    public static void main(String[] args) {
        try {
            AppConfig config = AppConfig.loadConfig();
            SessionManager sessionManager = new SessionManager();
            InMemoryLinkRepository repository = new InMemoryLinkRepository(sessionManager);
            NotificationService notifier = new NotificationService();
            LinkService service = new LinkService(repository, config, notifier);

            ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r);
                t.setDaemon(true);
                return t;
            });
            scheduler.scheduleAtFixedRate(repository::deleteExpired, 1, 1, TimeUnit.MINUTES);
            BufferedReader reader = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
            PrintWriter out = new PrintWriter(new OutputStreamWriter(System.out, StandardCharsets.UTF_8), true);

            out.println("Welcome to ShortURL Service");
            out.println("Commands: create <url> <maxClicks>, redirect <code_>, list, help, exit");

            while (true) {
                out.print("> ");
                out.flush();
                String input = reader.readLine();
                if (input == null) break;
                String[] parts = input.split(" ");

                if (parts.length == 0 || parts[0].isEmpty()) continue;

                if (parts[0].equalsIgnoreCase("exit")) {
                    repository.saveData();
                    break;
                } else if (parts[0].equalsIgnoreCase("help")) {
                    out.println("Commands: create <url> <maxClicks>, redirect <code_>, list, help, exit");
                } else if (parts[0].equalsIgnoreCase("create") && parts.length >= 3) {
                    try {
                        String url = parts[1];
                        int maxClicks = Integer.parseInt(parts[2]);
                        ShortLink link = service.createLink(url, UUID.randomUUID(), maxClicks);
                        out.println("Created: " + link.shortUrl());
                    } catch (NumberFormatException e) {
                        out.println("Error: Max clicks must be a number.");
                    }
                } else if (parts[0].equalsIgnoreCase("redirect") && parts.length >= 2) {
                    try {
                        String code = parts[1];
                        String originalUrl = service.handleRedirect(code);
                        out.println("Redirecting to: " + originalUrl);
                    } catch (Exception e) {
                        out.println("Error: " + e.getMessage());
                    }
                } else if (parts[0].equalsIgnoreCase("list")) {
                    List<ShortLink> links = repository.findAll();
                    if (links.isEmpty()) {
                        out.println("У вас нет ссылок");
                    } else {
                        links.forEach(link -> {
                            out.println("Оригинальный ресурс: " + link.originalUrl() + ", короткая ссылка: " + link.shortUrl());
                            out.println("Максимум переходов: " + link.maxClicks() + ", сделано переходов: " + link.clickCount());
                        });
                    }
                    out.flush();

                } else {
                    out.println("Unknown command or missing arguments.");
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}