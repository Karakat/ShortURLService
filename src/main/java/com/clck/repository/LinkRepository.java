package com.clck.repository;

import com.clck.domain.ShortLink;

import java.io.IOException;
import java.util.Optional;

public interface LinkRepository {
    void save(ShortLink link);
    Optional<ShortLink> findByCode(String code);
    void incrementClicks(String code);
    void deleteExpired();
    boolean exists(String code);
    java.util.List<ShortLink> findAll();
    void saveData() throws IOException;
}