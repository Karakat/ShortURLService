package com.clck.service;

import com.clck.config.AppConfig;
import com.clck.domain.*;
import com.clck.repository.LinkRepository;
import com.clck.util.CodeGenerator;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public class LinkService {
    private final LinkRepository repository;
    private final AppConfig config;
    private final NotificationService notifier;

    public LinkService(LinkRepository repository, AppConfig config, NotificationService notifier) {
        this.repository = repository;
        this.config = config;
        this.notifier = notifier;
    }

    public ShortLink createLink(String url, UUID userId, int maxClicks) {
        String code = CodeGenerator.generateUniqueCode();
        String shortUrl = config.baseDomain() + "/" + code;
        Instant expiresAt = Instant.now().plus(Duration.ofMinutes(config.defaultTtlMinutes()));

        ShortLink newLink = new ShortLink(
            UUID.randomUUID().toString(),
            code,
            shortUrl,
            url,
            userId,
            0,
            maxClicks > 0 ? maxClicks : config.defaultMaxClicks(),
            Instant.now(),
            expiresAt
        );

        repository.save(newLink);
        return newLink;
    }

    public String handleRedirect(String code) {
        Optional<ShortLink> linkOpt = repository.findByCode(code);

        if (linkOpt.isEmpty()) {
            throw new LinkNotFoundException("Link with code " + code + " not found.");
        }

        ShortLink link = linkOpt.get();

        if (link.isExpired()) {
            notifier.notifyExpiry(link.ownerId());
            throw new LinkExpiredException("Link with code " + code + " has expired.");
        }

        if (link.isLimitReached()) {
            notifier.notifyLimitReached(link.ownerId());
            throw new LinkLimitReachedException("Link with code " + code + " has reached its maximum click limit.");
        }

        repository.incrementClicks(code);
        return link.originalUrl();
    }
}