# Plan: Isolate Test Data from Production Storage

## Context
The `SessionManager` class uses hardcoded relative paths for `session.txt` and `data.txt`. When tests run, they instantiate `SessionManager`, which triggers file creation/overwriting in the production `sessions/` directory.

## Decisions
1.  **Dependency Injection for Paths**: Modify `SessionManager` to accept a `Path` for its base directory instead of using hardcoded strings.
2.  **JUnit 5 @TempDir**: Use `@TempDir` in `InMemoryLinkRepositoryTest` to provide a clean, isolated workspace for each test execution.
3.  **Maintain Defaults**: Provide a default constructor for `SessionManager` to maintain backward compatibility with the production `CliHandler`.

## Tasks

### Phase 1: Refactor SessionManager
- [ ] Modify `com.clck.util.SessionManager`:
    - [ ] Add `Path baseDirectory` as a constructor parameter.
    - [ ] Update path resolutions for `sessionFilePath` and `dataFilePath`.
    - [ ] Update constructor logic to handle directory creation based on the provided `baseDirectory`.
    - [ ] Add a default constructor that defaults to `Paths.get("sessions")`.
- [ ] Verify `CliHandler` still works with the default constructor.

### Phase 2: Update Tests
- [ ] Modify `com.clck.repository.InMemoryLinkRepositoryTest`:
    - [ ] Add `@TempDir Path tempDir`.
    - [ ] Update `setUp()` to instantiate `SessionManager` using `tempDir`.
- [ ] Run `InMemoryLinkRepositoryTest` to ensure it passes and no files are created in the `sessions/` directory.

## Validation
- Run `mvn test` and verify that `sessions/data.txt` remains unchanged.
- Run the CLI application and verify that it still correctly saves and loads data from the `sessions/` directory.
