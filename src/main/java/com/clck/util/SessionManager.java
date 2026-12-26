package com.clck.util;

import com.clck.config.AppConfig;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.UUID;

/** Хранит идентификатор сессии отдельно от общих данных ссылок. */
public final class SessionManager {
    /** Идентификатор владельца новых ссылок. */
    private UUID currentSessionId;
    /** Файл активной сессии. */
    private final Path session;
    /** Файл ссылок всех сессий. */
    private final Path dataFile;

    /** Открывает сессию в рабочем каталоге. */
    public SessionManager() throws IOException {
        this(Path.of(AppConfig.SESSION_DIRECTORY));
    }

    /**
     * Восстанавливает сессию или создаёт её, если UUID отсутствует.
     * @param directory каталог с файлами сессии и ссылок
     */
    public SessionManager(final Path directory) throws IOException {
        Files.createDirectories(directory);
        dataFile = directory.resolve(AppConfig.DATA_FILE);
        session = directory.resolve(AppConfig.SESSION_FILE);
        String value = Files.notExists(session)
                ? "" : Files.readString(session).strip();
        if (value.isEmpty()) {
            switchUser(UUID.randomUUID());
        } else {
            try {
                currentSessionId = parseUuid(value);
            } catch (IllegalArgumentException ex) {
                throw new IOException(session + ": invalid UUID", ex);
            }
        }
    }

    /**
     * Сохраняет выбранного пользователя до смены активной сессии.
     * @param owner идентификатор пользователя
     */
    public void switchUser(final UUID owner) throws IOException {
        writeFile(session, List.of(owner.toString()));
        currentSessionId = owner;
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
     * Сохраняет ссылки через временный файл в том же каталоге.
     * @param lines строки с данными ссылок
     */
    public void saveData(final List<String> lines) throws IOException {
        writeFile(dataFile, lines);
    }

    private static void writeFile(final Path file,
            final List<String> lines) throws IOException {
        Path temp = Files.createTempFile(file.getParent(),
                AppConfig.TEMP_PREFIX, AppConfig.TEMP_SUFFIX);
        try {
            Files.write(temp, lines);
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException
                    | FileAlreadyExistsException
                    | UnsupportedOperationException ex) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
