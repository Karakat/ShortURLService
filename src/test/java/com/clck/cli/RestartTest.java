package com.clck.cli;

import com.clck.config.AppConfig;
import com.clck.domain.LinkExpiredException;
import com.clck.domain.LinkLimitReachedException;
import com.clck.domain.LinkNotFoundException;
import com.clck.domain.ShortLink;
import com.clck.repository.InMemoryLinkRepository;
import com.clck.service.Browser;
import com.clck.service.LinkService;
import com.clck.service.NotificationService;
import com.clck.util.SessionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

class RestartTest {
    private static final String LIMIT_MESSAGE =
            "Лимит переходов ссылки достигнут, ссылка удалена";
    private final StringWriter console = new StringWriter();
    private final PrintWriter out = new PrintWriter(console, true);

    private final StringWriter log = new StringWriter();
    private final CliHandler cli = new CliHandler(new PrintWriter(log, true));

    @TempDir
    Path directory;
    private final AppConfig config = new AppConfig(1440, 100, "https://clck.ru");
    private final List<URI> opened = new ArrayList<>();
    private SessionManager session;
    private InMemoryLinkRepository links;
    private LinkService service;
    private Path data;
    private Path identity;

    @BeforeEach
    void restart() throws IOException {
        session = spy(new SessionManager(directory));
        links = new InMemoryLinkRepository(session);
        service = withBrowser(opened::add);
        data = session.getDataFilePath();
        identity = directory.resolve("session.txt");
    }

    private LinkService withBrowser(Browser browser) {
        return new LinkService(links, config, new NotificationService(out), browser);
    }

    private String run(String commands) throws IOException {
        console.getBuffer().setLength(0);
        cli.run(new BufferedReader(new StringReader(commands)),
                out, config, service, session);
        return console.toString();
    }

    @Test
    void domainErrorsAreLoggedAndSurviveSuccessfulCommands() throws IOException {
        run("list");
        assertFalse(cli.hasErrors());
        assertEquals("", log.toString());
        service = mock(LinkService.class);
        when(service.handleRedirect("Old123")).thenThrow(new LinkExpiredException("expired"));
        when(service.handleRedirect("Max123")).thenThrow(new LinkLimitReachedException("limit"));
        when(service.handleRedirect("Bad123")).thenThrow(new LinkNotFoundException("missing"));
        String output = run("""
                redirect Old123
                redirect Max123
                redirect Bad123
                help
                exit""");
        assertTrue(output.contains("help - показать"));
        assertTrue(cli.hasErrors());
        assertEquals(List.of(
                "ERROR stage=command type=LinkExpiredException",
                "ERROR stage=command type=LinkLimitReachedException",
                "ERROR stage=command type=LinkNotFoundException"
        ), log.toString().lines().toList());
    }

    @Test
    void restoresBothLinksAndEnforcesLimit() throws IOException {
        var owner = session.getCurrentSessionId();
        run("create https://example.org/?a=1#text 2\ncreate http://example.com 2");
        ShortLink first = links.findAll().get(0);
        ShortLink second = links.findAll().get(1);
        assertEquals(owner, first.ownerId());
        assertEquals(owner, second.ownerId());
        assertNotEquals(first.id(), second.id());
        assertFalse(run("redirect " + first.shortUrl() + "\nexit").contains(LIMIT_MESSAGE));
        restart();
        assertEquals(owner, session.getCurrentSessionId());
        assertEquals(List.of(new ShortLink(first.id(), first.shortCode(),
                first.shortUrl(), first.originalUrl(), owner, 1, 2,
                first.createdAt(), first.expiresAt()), second), links.findAll());
        String lastClick = run("redirect " + first.shortUrl() + "\nlist");
        assertTrue(lastClick.contains(LIMIT_MESSAGE));
        assertEquals(List.of(second), links.findAll());
        assertFalse(Files.readString(data).contains(first.shortCode()));
        restart();
        assertEquals(List.of(second), links.findAll());
        assertThrows(LinkNotFoundException.class,
                () -> service.handleRedirect(first.shortUrl()));
        assertEquals(List.of(URI.create(first.originalUrl()),
                URI.create(first.originalUrl())), opened);
    }

    @Test
    void singleUseLinkDisappearsImmediatelyAndStaysDeleted() throws IOException {
        run("create www.example.com 1");
        String url = links.findAll().get(0).shortUrl();
        String output = run("redirect " + url + "\nlist");
        assertTrue(output.contains(LIMIT_MESSAGE));
        assertTrue(output.contains("У вас нет ссылок"));
        assertTrue(links.findAll().isEmpty());
        assertEquals("", Files.readString(data));
        restart();
        assertThrows(LinkNotFoundException.class, () -> service.handleRedirect(url));
        assertEquals(List.of(URI.create("https://www.example.com")), opened);
    }

    @Test
    void startupRemovesPreviouslyExhaustedLinks() throws IOException {
        run("create https://old.example 1\ncreate https://active.example 2");
        var active = links.findAll().get(1);
        Files.writeString(data, Files.readString(data).replace("|0|1|", "|1|1|"));
        restart();
        assertEquals(List.of(active), links.findAll());
        assertFalse(Files.readString(data).contains("old.example"));
    }

    @Test
    void onlyBareWwwAddressesReceiveAnHttpsScheme() throws IOException {
        run("""
                create www.example.org/a%20b?q=1&n=2#top 2
                create https://example.com 2
                create http://www.example.com 2""");
        var expected = List.of("https://www.example.org/a%20b?q=1&n=2#top",
                "https://example.com", "http://www.example.com");
        var saved = links.findAll();
        assertEquals(expected, saved.stream().map(ShortLink::originalUrl).toList());
        var rows = Files.readAllLines(data);
        assertEquals(expected.size(), rows.size());
        for (int i = 0; i < rows.size(); i++) {
            String[] fields = rows.get(i).split("\\|", -1);
            assertEquals(9, fields.length);
            assertEquals(expected.get(i), fields[3]);
        }
        restart();
        assertEquals(saved, links.findAll());
        service.handleRedirect(saved.get(0).shortUrl());
        assertEquals(List.of(URI.create(expected.get(0))), opened);
    }

    @Test
    void helpDescribesEachCommandInRussian() throws IOException {
        String help = run("help\nexit");
        assertTrue(help.contains("create <url> <maxClicks> - создать"));
        assertTrue(help.contains("redirect <ссылка или код> - открыть"));
        assertTrue(help.contains("list - показать"));
        assertTrue(help.contains("help - показать"));
        assertTrue(help.contains("exit - завершить"));
    }

    @Test
    void lostSessionHidesButPreservesLegacyLinks() throws IOException {
        run("create https://example.org 3");
        assertEquals(new AppConfig(1440, 100, "clck"), config);
        String legacy = Files.readString(data).replace("https://clck.ru/", "clck/");
        Files.writeString(data, legacy);
        var owner = session.getCurrentSessionId();
        Files.delete(identity);
        restart();
        assertNotEquals(owner, session.getCurrentSessionId());
        var nextOwner = session.getCurrentSessionId();
        Files.writeString(identity, "");
        restart();
        assertNotEquals(nextOwner, session.getCurrentSessionId());
        assertFalse(run("list").contains("example.org"));
        assertEquals(legacy, Files.readString(data));
        var link = links.findAll().get(0);
        assertEquals(owner, link.ownerId());
        service.handleRedirect(config.baseDomain() + "/" + link.shortCode());
        assertEquals(List.of(URI.create(link.originalUrl())), opened);
    }

    @Test
    void invalidIdentityStopsStartup() throws IOException {
        run("create https://example.org 1");
        String before = Files.readString(data);
        Files.writeString(identity, "1-1-1-1-1");
        assertTrue(assertThrows(IOException.class, this::restart)
                .getMessage().contains("session.txt"));
        assertEquals("1-1-1-1-1", Files.readString(identity));
        assertEquals(before, Files.readString(data));
    }

    @Test
    void invalidMiddleRowNeverRewritesSnapshot() throws IOException {
        run("create https://example.org 1\ncreate https://example.com 2");
        List<String> rows = Files.readAllLines(data);
        String row = rows.get(0);
        for (String bad : List.of("bad", row, row.replace("|0|", "|X|"),
                row.replace(session.getCurrentSessionId().toString(), "bad"),
                row.substring(0, row.lastIndexOf('|') + 1) + "bad")) {
            String snapshot = String.join("\n", row, bad, rows.get(1));
            Files.writeString(data, snapshot);
            assertTrue(assertThrows(IOException.class, this::restart)
                    .getMessage().contains("data.txt: line 2:"));
            assertEquals(snapshot, Files.readString(data));
        }
    }

    @Test
    void browserFailureKeepsCounterAndConsoleRunning() throws IOException {
        run("create https://example.org 1");
        var link = links.findAll().get(0);
        for (Browser browser : List.<Browser>of(
                uri -> { throw new IOException("failure"); },
                uri -> { throw new UnsupportedOperationException("unavailable"); })) {
            service = withBrowser(browser);
            String output = run("redirect " + link.shortUrl() + "\nlist");
            assertTrue(output.contains("Откройте вручную: https://example.org"));
            assertTrue(output.contains("(0/1)"));
        }
        restart();
        assertEquals(List.of(link), links.findAll());
    }

    @Test
    void browserFailureRestoresPriorClicks() throws IOException {
        run("create https://example.org 3");
        String code = links.findAll().get(0).shortCode();
        run("redirect " + code);
        service = withBrowser(uri -> {
            throw new IOException("Нет браузера");
        });
        assertTrue(run("redirect " + code + "\nlist").contains("(1/3)"));
        restart();
        assertEquals(1, links.findByCode(code).orElseThrow().clickCount());
    }

    @Test
    void invalidShortUrlsNeverReachBrowser() throws IOException {
        run("create https://example.org 1");
        String url = links.findAll().get(0).shortUrl();
        for (String invalid : List.of(url + "/", url + "?q", url + "#",
                url.replace("https:", "http:"), url.replace("clck", "user@clck"),
                url.replace(".ru", ".ru:123"), url.replace(".ru", ".ru.example"),
                url.replace(".ru/", ".ru/path/"), url + "0")) {
            assertThrows(IllegalArgumentException.class, () -> service.handleRedirect(invalid));
        }
        assertTrue(opened.isEmpty());
        assertEquals(0, links.findAll().get(0).clickCount());
    }

    @Test
    void storedNonHttpDestinationIsNeverOpened() throws IOException {
        run("create https://example.org 1");
        String invalid = Files.readString(data).replace("https://example.org", "file:///example");
        Files.writeString(data, invalid);
        restart();
        assertThrows(IllegalArgumentException.class,
                () -> service.handleRedirect(links.findAll().get(0).shortUrl()));
        assertTrue(opened.isEmpty());
        assertEquals(invalid, Files.readString(data));
    }

    @Test
    void failedCommitNeverPublishesOrReopens() throws IOException {
        run("create https://example.org 1");
        var before = links.findAll();
        String snapshot = Files.readString(data);
        doThrow(new IOException("disk full")).when(session).saveData(anyList());
        assertFalse(run("create https://example.com 1").contains("Создана ссылка:"));
        String failed = run("redirect " + before.get(0).shortUrl());
        assertTrue(failed.contains("disk full"));
        assertFalse(failed.contains(LIMIT_MESSAGE));
        assertTrue(opened.isEmpty());
        assertEquals(before, links.findAll());
        assertEquals(snapshot, Files.readString(data));
        reset(session);
        assertTrue(run("create https://example.com 1").contains("Создана ссылка:"));
    }

    @Test
    void validatesInputAndUsesDefaults() throws IOException {
        for (String invalid : List.of("", "ftp://host", "https://host:99999", "http://host:0", "http:/path",
                "www.", "www.user@example.com", "www.example.com/|",
                "https://host/|", "https://host/\n", "https://host/\r")) {
            assertThrows(IllegalArgumentException.class, () ->
                    service.createLink(invalid, session.getCurrentSessionId(), 1));
        }
        assertTrue(run("create https://example.org abc").contains("целыми"));
        assertTrue(links.findAll().isEmpty());
        run("create https://example.org -1");
        var link = links.findAll().get(0);
        assertEquals(100, link.maxClicks());
        assertEquals(link.createdAt().plusSeconds(86400), link.expiresAt());
    }

    @Test
    void retriesCollisionsWithoutReplacingLinks() {
        var codes = new ArrayDeque<>(List.of("AbC123", "AbC123", "aBc123"));
        var owner = session.getCurrentSessionId();
        var custom = new AppConfig(1, 1, "https://short.example");
        service = new LinkService(links, custom, mock(NotificationService.class),
                opened::add, Clock.systemUTC(), () -> codes.isEmpty() ? "AbC123" : codes.remove());
        var first = service.createLink("https://one.example", owner, 1);
        var second = service.createLink("https://two.example", owner, 1);
        assertEquals("https://short.example/aBc123", second.shortUrl());
        assertThrows(IllegalStateException.class, () ->
                service.createLink("https://three.example", owner, 1));
        assertEquals(List.of(first, second), links.findAll());
        assertEquals(second.originalUrl(), service.handleRedirect(second.shortUrl()));
    }

    @Test
    void startupAndScheduledCleanupRetryAtExpiryBoundary() throws IOException {
        var clock = mock(Clock.class);
        Instant start = Instant.parse("2030-01-01T00:00:00Z");
        when(clock.instant()).thenReturn(start);
        var codes = new ArrayDeque<>(List.of("Old123", "New123"));
        service = new LinkService(links, config, mock(NotificationService.class),
                opened::add, clock, codes::remove);
        var owner = session.getCurrentSessionId();
        var old = service.createLink("http://old.example", owner, 1);
        when(clock.instant()).thenReturn(start.plusSeconds(60));
        var active = service.createLink("http://new.example", owner, 1);
        when(clock.instant()).thenReturn(old.expiresAt());
        assertThrows(LinkExpiredException.class, () -> service.handleRedirect(old.shortUrl()));
        assertTrue(opened.isEmpty());
        links = new InMemoryLinkRepository(session, clock);
        assertEquals(List.of(active), links.findAll());
        String snapshot = Files.readString(data);
        assertFalse(snapshot.contains(old.shortCode()));
        when(clock.instant()).thenReturn(active.expiresAt());
        doThrow(new IOException("disk full")).doCallRealMethod()
                .when(session).saveData(anyList());
        var output = new StringWriter();
        var writer = new PrintWriter(output);
        cli.cleanup(links, writer);
        assertTrue(output.toString().contains("disk full"));
        assertTrue(cli.hasErrors());
        assertTrue(log.toString().contains(
                "ERROR stage=cleanup type=UncheckedIOException cause=IOException"));
        assertEquals(snapshot, Files.readString(data));
        assertEquals(List.of(active), links.findAll());
        cli.cleanup(links, writer);
        assertTrue(links.findAll().isEmpty());
        assertEquals("", Files.readString(data));
    }

    @Test
    void ownerControlsLinksAcrossSessions() throws IOException {
        var owner = session.getCurrentSessionId();
        run("create https://example.org 3");
        var first = links.findAll().get(0);
        String code = first.shortCode();
        run("redirect " + code + "\nnewuser\ncreate https://example.org 2");
        var other = session.getCurrentSessionId();
        assertNotEquals(owner, other);
        assertNotEquals(code, links.findAll().get(1).shortCode());
        assertFalse(run("list").contains(code));
        assertTrue(run("edit " + code + " 5").contains("только для владельца"));
        assertTrue(run("delete " + code).contains("только для владельца"));
        run("login " + owner);
        restart();
        assertEquals(owner, session.getCurrentSessionId());
        run("edit " + code + " 1\nedit " + code + " 8 0");
        assertEquals(3, links.findByCode(code).orElseThrow().maxClicks());
        run("edit " + first.shortUrl() + " 5");
        assertEquals(first.expiresAt(), links.findByCode(code).orElseThrow().expiresAt());
        run("edit " + code + " 6 10");
        restart();
        var edited = links.findByCode(code).orElseThrow();
        assertEquals(1, edited.clickCount());
        assertEquals(6, edited.maxClicks());
        assertTrue(edited.expiresAt().isBefore(first.expiresAt()));
        run("delete " + code);
        restart();
        assertFalse(links.exists(code));
        assertEquals(other, links.findAll().get(0).ownerId());
    }

    @Test
    void cleanupNotifiesAfterCommit() throws IOException {
        run("create https://example.org 2");
        var link = links.findAll().get(0);
        var clock = mock(Clock.class);
        when(clock.instant()).thenReturn(link.createdAt());
        links = new InMemoryLinkRepository(session, clock,
                new NotificationService(out)::notifyRemoval);
        console.getBuffer().setLength(0);
        when(clock.instant()).thenReturn(link.expiresAt());
        cli.cleanup(links, out);
        assertTrue(console.toString().contains(link.shortCode()));
        assertTrue(console.toString().contains("истёк"));
        assertFalse(console.toString().contains(link.ownerId().toString()));
    }

    @Test
    void concurrentCleanupPreservesNewLinks() throws Exception {
        run("create https://example.org 1");
        var active = links.findAll().get(0);
        links.save(new ShortLink("old", "Old123", "clck/Old123",
                "http://old.example", active.ownerId(), 0, 1,
                Instant.EPOCH, Instant.EPOCH.plusSeconds(1)));
        var barrier = new CyclicBarrier(2);
        var cleanup = CompletableFuture.runAsync(() -> {
            try {
                barrier.await();
                links.deleteExpired();
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        });
        barrier.await();
        var created = service.createLink("https://new.example", active.ownerId(), 1);
        cleanup.get();
        assertEquals(List.of(active, created), links.findAll());
        assertFalse(Files.readString(data).contains("Old123"));
        restart();
        assertEquals(List.of(active, created), links.findAll());
    }
}
