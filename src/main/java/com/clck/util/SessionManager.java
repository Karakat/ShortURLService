package com.clck.util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.UUID;

/** Хранит идентификатор сессии отдельно от общих данных ссылок. */
public final class SessionManager {
    /** Идентификатор владельца новых ссылок. */
    private final UUID currentSessionId;
    /** Файл ссылок всех сессий. */
    private final Path dataFile;

    /** Открывает сессию в рабочем каталоге. */
    public SessionManager() throws IOException {
        this(Path.of("sessions"));
    }

    /**
     * Восстанавливает сессию или создаёт её, если UUID отсутствует.
     * @param directory каталог с файлами сессии и ссылок
     */
    public SessionManager(final Path directory) throws IOException {
        Files.createDirectories(directory);
        dataFile = directory.resolve("data.txt");
        Path session = directory.resolve("session.txt");
        String value = Files.notExists(session)
                ? "" : Files.readString(session).strip();
        if (value.isEmpty()) {
            currentSessionId = UUID.randomUUID();
            Files.writeString(session, currentSessionId.toString());
        } else {
            try {
                currentSessionId = parseUuid(value);
            } catch (IllegalArgumentException ex) {
                throw new IOException(session + ": invalid UUID", ex);
            }
        }
    }

    /**
     * Проверяет полноту записи UUID после вызова UUID.fromString.
     * @param value строковое представление UUID
     * @return идентификатор сессии
     */
    public static UUID parseUuid(final String value) {
        UUID id = UUID.fromString(value);
        if (!id.toString().equalsIgnoreCase(value)) {
            throw new IllegalArgumentException("Invalid UUID");
        }
        return id;
    }

    /**
     * Возвращает идентификатор владельца новых ссылок.
     * @return UUID текущей сессии
     */
    public UUID getCurrentSessionId() {
        return currentSessionId;
    }

    /**
     * Возвращает путь к файлу ссылок для диагностики ошибок.
     * @return путь к файлу data.txt
     */
    public Path getDataFilePath() {
        return dataFile;
    }

    /**
     * Читает все строки файла ссылок в кодировке UTF-8.
     * @return строки в исходном порядке
     */
    public List<String> loadData() throws IOException {
        return Files.notExists(dataFile)
                ? List.of() : Files.readAllLines(dataFile);
    }

    /**
     * Заменяет файл ссылок только атомарной операцией.
     * @param lines строки с данными ссылок
     */
    public void saveData(final List<String> lines) throws IOException {
        Path temp = Files.createTempFile(dataFile.getParent(), "links", ".tmp");
        try {
            Files.write(temp, lines);
            Files.move(temp, dataFile, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException ex) {
            Files.deleteIfExists(temp);
            throw ex;
        }
    }
}
