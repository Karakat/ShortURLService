package com.clck.domain;

public class LinkLimitReachedException extends RuntimeException {
    public LinkLimitReachedException(String message) {
        super(message);
    }
}