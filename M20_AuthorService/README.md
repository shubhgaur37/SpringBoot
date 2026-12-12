# Author Service

A reactive microservice for managing authors and their associations with books, built as part of a learning project exploring reactive programming and distributed backend systems using Spring WebFlux and Project Reactor.

The service uses functional routing and reactive database access to handle requests without relying on a traditional blocking persistence layer.

## Tech Stack

- Java 21
- Spring Boot 4.2.0 (as configured in `pom.xml`)
- Spring WebFlux and Project Reactor
- Spring Data R2DBC and PostgreSQL
- Jakarta Bean Validation, Lombok and Maven

## Features

- Create, retrieve and delete authors.
- Reuse existing authors when a matching author name is found.
- Manage many-to-many associations between authors and books through a junction table.
- Retrieve authors associated with a book as a JSON batch or a Server-Sent Events (SSE) stream.
- Prevent duplicate author-book associations using a composite primary key and PostgreSQL `ON CONFLICT DO NOTHING`.
- Validate incoming requests and handle reactive errors.

## Architecture

```mermaid
flowchart LR
    Client[Client / Bookstore Service] --> Router[Functional Router]
    Router --> Handler[Request Handler]
    Handler --> Service[Author Service]
    Service --> Repo[Reactive Repositories]
    Repo --> DB[(AuthorDB)]
```

Author Service owns author records and author-book associations. Bookstore Service owns book records in a separate database and communicates with Author Service over HTTP. The association table references book IDs but cannot enforce a foreign key against the remote database.

## API Endpoints

Base URL: `http://localhost:9090`

| Method | Endpoint | Description |
| --- | --- | --- |
| GET | `/authors` | Retrieve all authors |
| GET | `/authors/{id}` | Retrieve an author by ID |
| POST | `/authors` | Create or retrieve an author |
| DELETE | `/authors/{id}` | Delete an author |
| GET | `/authors/books/{bookId}` | Retrieve authors associated with a book |
| GET | `/authors/books/{bookId}/stream` | Stream authors associated with a book (SSE) |
| POST | `/authors/{authorId}/books/{bookId}` | Associate a book with an author |

Example request to create an author:

```bash
curl -X POST http://localhost:9090/authors \
  -H 'Content-Type: application/json' \
  -d '{"authorName":"Jane Austen","authorDescription":"English novelist"}'
```

## Getting Started

1. Install Java 21 and PostgreSQL. The Maven Wrapper is included in the repository.
2. Create a PostgreSQL database named `AuthorDB` (use the quoted name if creating it through SQL).
3. Update the connection URL, username and password under `spring.r2dbc` in `src/main/resources/application.yaml` to match your local PostgreSQL configuration.
4. Start the service from the repository root:

   ```bash
   ./mvnw spring-boot:run
   ```

   On Windows, use `mvnw.cmd spring-boot:run`.

The service runs on port `9090`. Database tables and sample records are initialized from `schema.sql` and `data.sql` at startup. Seeded author-book associations assume book IDs 1–3 in the companion Bookstore database.

## Learning Resources

The project includes an incremental [learning guide](learnings/README.md) covering publisher composition, functional WebFlux endpoints, lazy execution, validation, reactive error handling, R2DBC entity mapping, idempotency and concurrency.

For the complete microservice workflow, use this repository alongside `M20_Bookstore`.

## Project Scope

This is an educational implementation rather than a production-ready service. Database integrity is enforced locally; cross-service consistency and concurrent author creation are areas for further exploration. The learning guide discusses these limitations in more detail.
