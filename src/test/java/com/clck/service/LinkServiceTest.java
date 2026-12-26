package com.clck.service;

import com.clck.config.AppConfig;
import com.clck.domain.LinkLimitReachedException;
import com.clck.domain.LinkNotFoundException;
import com.clck.domain.LinkExpiredException;
import com.clck.domain.ShortLink;
import com.clck.repository.LinkRepository;
import org.junit.jupiter.api.*;
import org.mockito.Mockito;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class LinkServiceTest {
    private LinkRepository repository;
    private LinkService linkService;

    String code = "AbC123";
    String originalUrl = "http://original.com";
    String shortUrl = "testShortUrl/" + code;

    @BeforeEach
    void setUp() {
        repository = Mockito.mock(LinkRepository.class);
        linkService = new LinkService(repository, new AppConfig(1440, 100, "https://clck.ru"),
                Mockito.mock(NotificationService.class), uri -> { });
    }

    @Test
    void createLink_ShouldSaveLink() {
        String url = "http://example.com";
        UUID userId = UUID.randomUUID();
        int maxClicks = 10;

        ShortLink result = linkService.createLink(url, userId, maxClicks);

        assertNotNull(result);
        assertEquals(url, result.originalUrl());
        verify(repository, times(1)).save(any(ShortLink.class));
    }

    @Test
    void handleRedirect_ShouldReturnUrl_WhenLinkExists() {

        ShortLink link = new ShortLink("1", code, shortUrl, originalUrl, UUID.randomUUID(), 0, 10, java.time.Instant.now(), java.time.Instant.now().plusSeconds(3600));

        when(repository.findByCode(code)).thenReturn(Optional.of(link));

        String result = linkService.handleRedirect(code);

        assertEquals(originalUrl, result);
        verify(repository, times(1)).incrementClicks(code);
    }

    @Test
    void handleRedirect_ShouldThrowLinkNotFoundException_WhenLinkDoesNotExist() {
        when(repository.findByCode("Absent")).thenReturn(Optional.empty());

        assertThrows(LinkNotFoundException.class, () -> linkService.handleRedirect("Absent"));
    }

    @Test
    void handleRedirect_ShouldThrowLinkExpiredException_WhenLinkIsExpired() {
        String code = "Old123";
        ShortLink link = new ShortLink("1", code, shortUrl, originalUrl, UUID.randomUUID(), 0, 10, java.time.Instant.now().minusSeconds(3600), java.time.Instant.now().minusSeconds(3600));

        when(repository.findByCode(code)).thenReturn(Optional.of(link));

        assertThrows(LinkExpiredException.class, () -> linkService.handleRedirect(code));
    }

    @Test
    void handleRedirect_ShouldThrowLinkLimitReachedException_WhenMaxClicksReached() {
        String code = "Max123";
        ShortLink link = new ShortLink("1", code, shortUrl, originalUrl, UUID.randomUUID(), 10, 10, java.time.Instant.now(), java.time.Instant.now().plusSeconds(3600));

        when(repository.findByCode(code)).thenReturn(Optional.of(link));

        assertThrows(LinkLimitReachedException.class, () -> linkService.handleRedirect(code));
    }
}