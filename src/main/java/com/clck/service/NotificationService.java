package com.clck.service;

import com.clck.domain.ShortLink;
import java.util.UUID;

public class NotificationService {
    public void notifyExpiry(UUID userId) {
        System.out.println("Notification: Link expired for user " + userId);
    }

    public void notifyLimitReached(UUID userId) {
        System.out.println("Notification: Click limit reached for user " + userId);
    }
}