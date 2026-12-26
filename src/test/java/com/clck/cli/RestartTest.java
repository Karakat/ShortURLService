package com.clck.cli;

import com.clck.config.AppConfig;
import com.clck.domain.LinkExpiredException;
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
        CliHandler.run(new BufferedReader(new StringReader(commands)),
                out, config, links, service, session.getCurrentSessionId());
        return console.toString();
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
        run("create www.example.org/a%20b?q=1&n=2#top 2\n"
                + "create https://example.com 2\n"
                + "create http://www.example.com 2");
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
        assertEquals(config, new AppConfig(1440, 100, "clck"));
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
            assertTrue(output.contains("Open manually: https://example.org"));
            assertTrue(output.contains("(0/1)"));
        }
        restart();
        assertEquals(List.of(link), links.findAll());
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
        assertFalse(run("create https://example.com 1").contains("Created:"));
        String failed = run("redirect " + before.get(0).shortUrl());
        assertTrue(failed.contains("was not saved"));
        assertFalse(failed.contains(LIMIT_MESSAGE));
        assertEquals(1, opened.size());
        assertEquals(before, links.findAll());
        assertEquals(snapshot, Files.readString(data));
        reset(session);
        assertTrue(run("create https://example.com 1").contains("Created:"));
    }

    @Test
    void validatesInputAndUsesDefaults() throws IOException {
        for (String invalid : List.of("", "ftp://host", "http:/path",
                "www.", "www.user@example.com", "www.example.com/|",
                "https://host/|", "https://host/\n", "https://host/\r")) {
            assertThrows(IllegalArgumentException.class, () ->
                    service.createLink(invalid, session.getCurrentSessionId(), 1));
        }
        assertTrue(run("create https://example.org abc").contains("integer"));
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
        CliHandler.cleanup(links, writer);
        assertTrue(output.toString().contains("disk full"));
        assertEquals(snapshot, Files.readString(data));
        assertEquals(List.of(active), links.findAll());
        CliHandler.cleanup(links, writer);
        assertTrue(links.findAll().isEmpty());
        assertEquals("", Files.readString(data));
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
