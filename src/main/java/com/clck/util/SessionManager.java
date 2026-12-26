package com.clck.util;

import java.io.*;
import java.nio.file.*;
import java.util.*;

public class SessionManager {
    private static final String SESSION_FILE = "session.txt";
    private static final String DATA_FILE = "data.txt";
    
    private final Path sessionDirPath;
    private final Path sessionFilePath;
    private final Path dataFilePath;

    public SessionManager() throws IOException {
        this(Paths.get("sessions"));
    }

    public SessionManager(Path baseDirectory) throws IOException {
        this.sessionDirPath = baseDirectory;
        this.sessionFilePath = sessionDirPath.resolve(SESSION_FILE);
        this.dataFilePath = sessionDirPath.resolve(DATA_FILE);

        if (!Files.exists(sessionDirPath)) {
            Files.createDirectories(sessionDirPath);
        }

        if (Files.exists(sessionFilePath)) {
            String content = Files.readString(sessionFilePath).trim();
            if (!content.isEmpty()) {
                currentSessionId = UUID.fromString(content);
            }
        }

        if (currentSessionId == null) {
            currentSessionId = UUID.randomUUID();
            saveSession();
            try {
                Files.writeString(dataFilePath, "");
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }

    private UUID currentSessionId;

    private void saveSession() throws IOException {
        Files.writeString(sessionFilePath, currentSessionId.toString());
    }

    public UUID getCurrentSessionId() {
        return currentSessionId;
    }

    public Path getDataFilePath() {
        return dataFilePath;
    }

    public List<String> loadData() throws IOException {
        if (currentSessionId == null) {
            return new ArrayList<>();
        }
        Path path = getDataFilePath();
        if (!Files.exists(path)) {
            return new ArrayList<>();
        }
        return Files.readAllLines(path);
    }

    public void saveData(List<String> data) throws IOException {
        if (currentSessionId == null) {
            return;
        }
        Files.write(getDataFilePath(), data);
    }
}
