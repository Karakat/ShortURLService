package com.clck.repository;

import com.clck.domain.ShortLink;
import com.clck.util.SessionManager;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;
import org.mockito.MockitoAnnotations;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class InMemoryLinkRepositoryTest {
    private InMemoryLinkRepository repository;
    private SessionManager sessionManager;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() throws IOException {
        MockitoAnnotations.openMocks(this);
        sessionManager = new SessionManager(tempDir);
        repository = new InMemoryLinkRepository(sessionManager);
    }

    @Test
    void save_ShouldStoreLink() {
        ShortLink link = new ShortLink("1", "code1", "http://url1", "www.youtube.com", UUID.randomUUID(), 0, 10, Instant.now(), Instant.now().plusSeconds(1000));
        repository.save(link);
        assertTrue(repository.exists("code1"));
    }

    @Test
    void findByCode_ShouldReturnLink() {
        ShortLink link = new ShortLink("1", "code1", "http://url1", "www.youtube.com", UUID.randomUUID(), 0, 10, Instant.now(), Instant.now().plusSeconds(3600));
        repository.save(link);
        assertTrue(repository.findByCode("code1").isPresent());
    }

    @Test
    void findByCode_ShouldReturnEmpty_WhenCodeDoesNotExist() {
        assertFalse(repository.findByCode("nonexistent").isPresent());
    }

    @Test
    void incrementClicks_ShouldUpdateCount() {
        ShortLink link = new ShortLink("1", "code1", "http://url1", "www.youtube.com", UUID.randomUUID(), 0, 10, Instant.now(), Instant.now().plusSeconds(3600));
        repository.save(link);
        repository.incrementClicks("code1");

        ShortLink updatedLink = repository.findByCode("code1").get();
        assertEquals(1, updatedLink.clickCount());
    }

    @Test
    void deleteExpired_ShouldRemoveExpiredLinks() {
        ShortLink expiredLink = new ShortLink("1", "expired", "url", "www.youtube.com", UUID.randomUUID(), 0, 10, Instant.now().minusSeconds(1000), Instant.now().minusSeconds(1000));
        ShortLink validLink = new ShortLink("1", "valid", "url", "www.youtube.com", UUID.randomUUID(), 0, 10, Instant.now(), Instant.now().plusSeconds(1000));

        repository.save(expiredLink);
        repository.save(validLink);

        repository.deleteExpired();

        assertFalse(repository.findByCode("expired").isPresent());
        assertTrue(repository.findByCode("valid").isPresent());
    }

    @Test
    void exists_ShouldReturnTrue_WhenLinkExists() {
        ShortLink link = new ShortLink("1", "code1", "http://url1", "www.youtube.com", UUID.randomUUID(), 0, 10, Instant.now(), Instant.now().plusSeconds(1000));
        repository.save(link);
        assertTrue(repository.exists("code1"));
    }
}
