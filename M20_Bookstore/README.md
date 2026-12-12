# Bookstore Service

A reactive microservice for managing books and communicating with a separate Author Service, built as part of a learning project exploring Spring WebFlux, Project Reactor and distributed backend systems.

The project demonstrates how reactive HTTP endpoints, database operations and inter-service requests can be composed into a single reactive workflow.

## Tech Stack

- Java 21
- Spring Boot 4.2.0 (as configured in `pom.xml`)
- Spring WebFlux, Project Reactor and WebClient
- Spring Data R2DBC and PostgreSQL
- Jakarta Bean Validation, Lombok and Maven

## Features

- Create and retrieve books.
- Filter books by author or price range.
- Retrieve books as a JSON batch or a Server-Sent Events (SSE) stream.
- Create or retrieve authors and associate them with newly created books through Author Service.
- Handle reactive HTTP errors and apply timeout-based retries to author creation.
- Explore local reactive transaction management and cross-service consistency.

## Architecture

```mermaid
flowchart LR
    Client[Client] --> Controller[Book Controller]
    Controller --> Service[Book Service]
    Service --> Repo[Reactive Book Repository]
    Repo --> BookDB[(BookStoreDB)]
    Service --> WebClient[WebClient]
    WebClient --> Author[Author Service]
    Author --> AuthorDB[(AuthorDB)]
```

Each service owns its own database. Bookstore stores book records, while Author Service manages author records and author-book associations. Communication between the services takes place over HTTP using WebClient.

### Book Creation Workflow

1. Check whether the book title already exists.
2. Request an existing or new author from Author Service.
3. Save the book in the local database.
4. Link the book to its author through Author Service.
5. Return the created book after the linking request completes successfully.

The local transaction does not extend to remote database operations. A remote write may remain committed even if the local workflow fails.

## API Endpoints

Base URL: `http://localhost:8080`

| Method | Endpoint | Description |
| --- | --- | --- |
| GET | `/books` | Retrieve all books |
| GET | `/books?author={author}` | Filter books by author |
| GET | `/books?min={min}&max={max}` | Filter books by price range |
| GET | `/books/stream` | Stream books (SSE); optional `author` filter |
| GET | `/books/{bookId}` | Retrieve a book by ID |
| POST | `/books` | Create a book and associate it with an author |
| GET | `/books/{bookId}/authors` | Retrieve authors associated with a book |

Example request to create a book:

```bash
curl -X POST http://localhost:8080/books \
  -H 'Content-Type: application/json' \
  -d '{"title":"Pride and Prejudice","author":"Jane Austen","price":499.0}'
```

Example streaming request:

```bash
curl -N http://localhost:8080/books/stream
```

## Getting Started

1. Install Java 21 and PostgreSQL. The Maven Wrapper is included in the repository.
2. Create a PostgreSQL database named `BookStoreDB` (use the quoted name if creating it through SQL).
3. Update the connection URL, username and password under `spring.r2dbc` in `src/main/resources/application.yaml`.
4. Start the companion `M20_AuthorService` on port `9090`. The WebClient base URL is configured in `WebClientConfig.java`.
5. Start Bookstore from the repository root:

   ```bash
   ./mvnw spring-boot:run
   ```

   On Windows, use `mvnw.cmd spring-boot:run`.

Bookstore runs on port `8080` by default. Database tables and sample records are initialized from `schema.sql` and `data.sql` at startup.

> **Development database only:** The current Bookstore schema script drops and recreates the books table on startup. Existing book data will be lost.

## Learning Resources

The project includes an incremental [learning guide](learnings/README.md) covering WebClient, reactive publisher composition, HTTP error handling, timeouts, retries, R2DBC and reactive transaction boundaries. Start with the Author Service learning guide for the reactive fundamentals.

## Project Scope

This is an educational implementation rather than a production-ready service. Duplicate book detection is application-level, and the creation workflow does not provide atomic transactions across services. These limitations are discussed in the learning guide as opportunities for further exploration.
