package com.clck.util;

import com.clck.config.AppConfig;
import java.security.SecureRandom;

/** Генерирует коды для коротких ссылок. */
public final class CodeGenerator {
    /** Общий генератор случайных чисел. */
    private static final SecureRandom RANDOM = new SecureRandom();

    private CodeGenerator() {
    }

    /**
     * Генерирует код, занятость которого проверяет вызывающий метод.
     * @return код из символов заданного алфавита
     */
    public static String generateUniqueCode() {
        String alphabet = AppConfig.ALPHABET;
        StringBuilder code = new StringBuilder(AppConfig.CODE_LENGTH);
        for (int i = 0; i < AppConfig.CODE_LENGTH; i++) {
            code.append(alphabet.charAt(RANDOM.nextInt(alphabet.length())));
        }
        return code.toString();
    }
}
