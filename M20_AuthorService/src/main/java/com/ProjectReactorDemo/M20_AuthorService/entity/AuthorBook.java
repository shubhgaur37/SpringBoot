package com.ProjectReactorDemo.M20_AuthorService.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Embedded;
import org.springframework.data.relational.core.mapping.Table;

// Represents a junction table that maintains the many-to-many
// relationship between authors and books.
//
// One author can write multiple books, and one book can have
// multiple authors.
//
// Unlike JPA, Spring Data R2DBC does not automatically manage
// many-to-many relationships using @ManyToMany and @JoinTable.
// Therefore, we explicitly represent and manage the junction table.
@Table("author_books")
@Data
@AllArgsConstructor
@NoArgsConstructor
public class AuthorBook {

    // Identifies AuthorBookId as the composite primary key.
    //
    // @Embedded maps the individual fields of AuthorBookId
    // directly into the author_books table instead of creating
    // a separate column or table for the embedded object.
    //
    // The default NamingStrategy converts camelCase into snake_case:
    //
    // authorId -> author_id
    // bookId   -> book_id
    //
    // Unlike JPA, which uses @EmbeddedId, Spring Data R2DBC
    // uses @Id together with @Embedded for composite primary keys.
    //
    // @Embedded.Nullable indicates that the embedded object should
    // be null when all its corresponding database columns are null.
    // It does not make the primary key columns nullable in PostgreSQL.
    @Id
    @Embedded.Nullable
    AuthorBookId authorBookId;


    /*
     * KEY LEARNINGS:
     *
     * 1. JUNCTION TABLE:
     *
     *    A junction table is used to represent a many-to-many
     *    relationship between two entities.
     *
     *    Instead of maintaining List<Long> bookIds in Author
     *    and List<Long> authorIds in Book, we maintain the
     *    associations in a separate table.
     *
     *    This avoids maintaining the same relationship
     *    independently on both sides.
     *
     *
     * 2. COMPOSITE PRIMARY KEY:
     *
     *    A composite primary key consists of multiple columns
     *    that together uniquely identify a database record.
     *
     *    In our case:
     *
     *    PRIMARY KEY (author_id, book_id)
     *
     *    Example:
     *
     *    author_id     book_id
     *    ---------------------
     *    1             101
     *    1             102
     *    2             101
     *    2             103
     *
     *    Individual author IDs and book IDs can be repeated,
     *    but their combination must be unique.
     *
     *    Therefore, we do not require a separate auto-incrementing
     *    primary key for this junction table.
     *
     *
     * 3. COMPOSITE KEY: JPA VS SPRING DATA R2DBC:
     *
     *    Spring Data JPA:
     *
     *    @EmbeddedId
     *    AuthorBookId authorBookId;
     *
     *    The composite ID class is annotated with @Embeddable.
     *
     *
     *    Spring Data R2DBC (4.0 onwards):
     *
     *    @Id
     *    @Embedded.Nullable
     *    AuthorBookId authorBookId;
     *
     *    The composite ID class does not require @Embeddable.
     *
     *    Spring Data R2DBC uses its own relational mapping
     *    infrastructure rather than Hibernate.
     *
     *
     * 4. HOW @Embedded WORKS INTERNALLY:
     *
     *    Consider the following composite ID class:
     *
     *    public class AuthorBookId {
     *        Long authorId;
     *        Long bookId;
     *    }
     *
     *    Without considering the database representation,
     *    our Java object structure looks like:
     *
     *    AuthorBook
     *        |
     *        AuthorBookId
     *            |
     *            authorId = 1
     *            bookId   = 101
     *
     *    @Embedded flattens the fields of the embedded object
     *    into columns of the parent entity's database table.
     *
     *    PostgreSQL representation:
     *
     *    author_books
     *
     *    author_id     book_id
     *    ---------------------
     *    1             101
     *
     *    Spring Data does not create a separate authorBookId
     *    column or a separate AuthorBookId table.
     *
     *
     * 5. @Embedded.Nullable VS @Embedded.Empty:
     *
     *    @Embedded.Nullable:
     *
     *    If all columns associated with the embedded object
     *    contain NULL, the embedded object is mapped to null.
     *
     *
     *    @Embedded.Empty:
     *
     *    If all columns associated with the embedded object
     *    contain NULL, Spring Data attempts to instantiate
     *    an embedded object with empty or null field values.
     *
     *
     *    These annotations determine how Spring Data reconstructs
     *    the embedded Java object when reading database records.
     *
     *    They do not define database-level NULL constraints.
     *
     *    In our junction table, both primary key columns
     *    must be non-null regardless of the annotation used.
     *
     *
     * 6. DATABASE SCHEMA:
     *
     *    CREATE TABLE IF NOT EXISTS author_books (
     *        author_id BIGINT NOT NULL,
     *        book_id BIGINT NOT NULL,
     *
     *        PRIMARY KEY (author_id, book_id),
     *
     *        FOREIGN KEY (author_id) REFERENCES authors(id)
     *    );
     *
     *    The @Id annotation identifies the composite ID
     *    at the application mapping level.
     *
     *    The actual composite primary key constraint is
     *    explicitly defined in schema.sql.
     *
     *    Spring Data R2DBC does not automatically create
     *    or modify the database schema.
     *
     *
     * 7. RELATIONSHIPS ACROSS MICROSERVICES:
     *
     *    AuthorService owns:
     *
     *    - authors table
     *    - author_books junction table
     *
     *    BookService owns:
     *
     *    - Books table
     *
     *    Since the two services use separate databases,
     *    we can enforce a database-level foreign key
     *    for author_id but not for book_id.
     *
     *    author_id -> Database-enforced foreign key.
     *    book_id   -> Logical cross-service reference.
     *
     *    The existence of a book can be verified by
     *    communicating with BookService using WebClient.
     *
     *    Cross-service referential integrity must be
     *    managed explicitly at the application level.
     *
     *
     * 8. BIDIRECTIONAL RELATIONSHIP:
     *
     *    The junction table allows us to retrieve associations
     *    in both directions without duplicating relationship data.
     *
     *
     *    Retrieve all book IDs associated with an author:
     *
     *    SELECT book_id
     *    FROM author_books
     *    WHERE author_id = 1;
     *
     *
     *    Retrieve all author IDs associated with a book:
     *
     *    SELECT author_id
     *    FROM author_books
     *    WHERE book_id = 101;
     *
     *
     *    This provides bidirectional navigation at the query
     *    and application level rather than ORM-managed
     *    bidirectional entity mapping.
     *
     *    Spring Data R2DBC does not automatically fetch
     *    the associated Book or Author objects.
     *
     *
     * 9. REACTIVE REPOSITORY WITH COMPOSITE ID:
     *
     *    Since the primary key is represented by AuthorBookId,
     *    the repository must use AuthorBookId as its ID type.
     *
     *    public interface AuthorBookRepository
     *            extends ReactiveCrudRepository<AuthorBook, AuthorBookId> {
     *
     *    }
     *
     *    Example:
     *
     *    authorBookRepository.findById(
     *            new AuthorBookId(1L, 101L));
     *
     *
     * 10. INSERTING ENTITIES WITH COMPOSITE PRIMARY KEYS:
     *
     *     By default, Spring Data uses the ID to determine
     *     whether an entity is new, unless another new-entity
     *     detection mechanism has been configured.
     *
     *     ID == null -> INSERT
     *     ID != null -> UPDATE
     *
     *     Unlike our Book and Author entities, the composite ID
     *     is not automatically generated by PostgreSQL.
     *
     *     We explicitly populate both authorId and bookId
     *     before persisting the association.
     *
     *     Therefore, the composite ID is already non-null
     *     when repository.save() is invoked.
     *
     *     Spring Data may consequently treat the entity
     *     as an existing entity and attempt an UPDATE
     *     instead of an INSERT.
     *
     *     To explicitly perform an INSERT, we can use:
     *
     *     r2dbcEntityTemplate.insert(authorBook);
     *
     *     This returns a Mono<AuthorBook>.
     *
     *     The INSERT operation executes upon subscription.
     *
     *     Alternatively, we can implement
     *     Persistable<AuthorBookId> and customize the isNew()
     *     method to control new-entity detection.
     *
     *
     * 11. IMPORTANT DISTINCTION:
     *
     *     @Table:
     *         Maps the entity to a database table.
     *
     *     @Id:
     *         Identifies the entity's primary key.
     *
     *     @Embedded:
     *         Flattens the fields of a nested Java object
     *         into columns of the parent entity's table.
     *
     *     NamingStrategy:
     *         Converts camelCase field names into snake_case
     *         database column names by default.
     *
     *     PRIMARY KEY:
     *         Enforces uniqueness at the database level.
     *
     *     FOREIGN KEY:
     *         Enforces referential integrity at the database level.
     *
     *     WebClient:
     *         Enables communication between independent
     *         reactive microservices.
     *
     */
}