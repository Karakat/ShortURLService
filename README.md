# ShortURL Service

A production-ready URL shortener service built with Java 17, following Clean Architecture and SOLID principles.

## Features
- **URL Shortening**: Generate unique short codes for long URLs.
- **Redirects**: Redirect users to original URLs using short codes.
- **Click Tracking**: Track and enforce maximum click limits per link.
- **Expiration**: Automatically handle expired links.
- **CLI Interface**: Simple command-line interaction.

## Architecture
The project is strictly divided into layers to ensure separation of concerns:
- **Domain Layer**: Contains core entities (`ShortLink`) and custom exceptions. It has no dependencies on other layers.
- **Repository Layer**: Defines the data access contract and provides an in-memory implementation.
- **Service Layer**: Contains the primary business logic (shortening, validation, redirection).
- **CLI Layer**: The presentation layer for user interaction.

## Design Decisions
- **Clean Architecture**: Ensures that business logic is decoupled from infrastructure and UI.
- **Dependency Injection**: Uses constructor-based manual injection to maintain loose coupling.
- **Thread Safety**: Uses `ConcurrentHashMap` in the repository for thread-safe storage.
- **Immutability**: Uses Java `record` for domain entities to ensure thread safety and data integrity.

## Getting Started

### Prerequisites
- Java 17+
- Maven 3.6+

### Installation
Clone the repository and build the project:
```bash
git clone <repository_url>
cd ShortURLService
mvn clean install
```

## Usage
Run the application:
```bash
mvn exec:java -Dexec.mainClass="com.clck.cli.Main"
```

### Commands
- `create <url> <maxClicks>`: Create a new short link.
- `redirect <code_>`: Get the original URL for a short code.
- `help`: Show available commands.
- `exit`: Close the application.

## Testing
Tests are located in `src/test/tests`.

### Running Tests
Execute all tests using Maven:
```bash
mvn test
```

### Coverage
The project aims for high code coverage and includes unit tests for service logic and repository interactions.
