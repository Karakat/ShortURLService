package com.clck.util;

import java.security.SecureRandom;

/** Генерирует коды для коротких ссылок. */
public final class CodeGenerator {
    /** Символы, не требующие кодирования в URL. */
    private static final String ALPHABET = "abcdefghijklmnopqrstuvwxyz"
            + "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    /** Длина короткого кода. */
    private static final int LENGTH = 6;
    /** Общий генератор случайных чисел. */
    private static final SecureRandom RANDOM = new SecureRandom();

    private CodeGenerator() {
    }

    /**
     * Генерирует код, занятость которого проверяет вызывающий метод.
     * @return шесть латинских букв или цифр
     */
    public static String generateUniqueCode() {
        StringBuilder code = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            code.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return code.toString();
    }
}
