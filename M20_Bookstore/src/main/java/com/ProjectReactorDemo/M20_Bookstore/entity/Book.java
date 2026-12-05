package com.ProjectReactorDemo.M20_Bookstore.entity;

import com.ProjectReactorDemo.M20_Bookstore.dto.BookDTO;
import lombok.Builder;
import lombok.Getter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.relational.core.mapping.Table;

import java.time.LocalDateTime;

// Maps the Book class to the Books table in PostgreSQL.
// Unlike JPA, Spring Data R2DBC does not require the @Entity annotation.
//
// Spring Data R2DBC uses field-based access by default.
// Therefore, explicit setter methods are not required to populate
// mutable entity fields, including the generated ID and auditing fields.
@Table("Books")
@Getter
@Builder
public class Book {

    // Identifies the primary key field of the entity.
    // The actual primary key constraint is defined in schema.sql.
    //
    // PostgreSQL automatically generates the ID using an identity column.
    // Spring Data R2DBC retrieves the generated ID after insertion
    // and populates it in the saved entity.
    @Id
    Long id;

    String title;
    String author;
    Double price;

    // Spring Data R2DBC uses a default NamingStrategy that converts
    // camelCase Java field names into snake_case database column names.
    //
    // createdAt -> created_at
    // updatedAt -> updated_at
    //
    // Therefore, explicitly specifying @Column("created_at") or
    // @Column("updated_at") is not required here.
    //
    // The auditing annotations are responsible for timestamp generation,
    // not for mapping Java fields to database columns.


    // Automatically populated by Spring Data R2DBC auditing
    // when a new entity is persisted.
    //
    // The timestamp is generated at the application level
    // before executing the INSERT query.
    //
    // Auditing does not modify this field during subsequent updates.
    // Requires @EnableR2dbcAuditing.
    @CreatedDate
    LocalDateTime createdAt;

    // Automatically populated by Spring Data R2DBC auditing
    // whenever an entity is created or updated, by default.
    //
    // The timestamp is generated before executing the
    // INSERT or UPDATE query.
    //
    // Requires @EnableR2dbcAuditing.
    @LastModifiedDate
    LocalDateTime updatedAt;

    public static Book fromBookDTO(BookDTO bookDTO) {
        return Book.builder()

                // ID is intentionally not populated.
                // A null ID identifies this as a new entity by default.
                // PostgreSQL generates the ID during insertion.

                // Timestamps are also not populated from the request.
                // Spring Data R2DBC auditing manages these fields.

                .title(bookDTO.getTitle())
                .author(bookDTO.getAuthor())
                .price(bookDTO.getPrice())
                .build();
    }

    /*
     * KEY LEARNINGS:
     *
     * 1. SPRING DATA JPA VS SPRING DATA R2DBC:
     *
     *    Spring Data JPA commonly uses Hibernate as an ORM implementation,
     *    whereas Spring Data R2DBC provides lightweight object-relational
     *    mapping for reactive database operations.
     *
     *    Spring Data R2DBC does not use Hibernate.
     *
     *
     * 2. DATABASE SCHEMA MANAGEMENT:
     *
     *    Unlike Hibernate, Spring Data R2DBC does not provide
     *    ddl-auto functionality (create, update, validate, etc.).
     *
     *    Defining an entity does not automatically create its
     *    corresponding database table.
     *
     *    Therefore, we explicitly define:
     *
     *    schema.sql : Creates the database tables.
     *    data.sql   : Inserts initial data into the tables.
     *
     *    Spring Boot executes these scripts during application
     *    startup when spring.sql.init.mode is set to always.
     *
     *
     * 3. ENTITY MODIFICATIONS:
     *
     *    Adding a new field to the Book class does not automatically
     *    add a corresponding column to the database table.
     *
     *    Unlike Hibernate's ddl-auto: update, we must explicitly
     *    modify the database schema using SQL statements.
     *
     *    Example:
     *
     *    ALTER TABLE "Books" ADD COLUMN quantity INTEGER;
     *
     *    CREATE TABLE IF NOT EXISTS only creates a table if it
     *    does not already exist. It does not update existing tables.
     *
     *
     * 4. FEATURES NOT PROVIDED BY SPRING DATA R2DBC:
     *
     *    - Support for @Entity and @GeneratedValue annotations from JPA.
     *    - Automatic schema generation and updates.
     *    - Automatic dirty checking.
     *    - Lazy loading of entity relationships.
     *    - JPA persistence context.
     *
     *    However, Spring Data R2DBC supports reactive repositories,
     *    transactions, derived query methods and custom SQL queries.
     *
     *
     * 5. DATABASE MIGRATIONS:
     *
     *    In production applications, tools such as Flyway and
     *    Liquibase are generally used to manage schema changes.
     *
     *    Example:
     *
     *    V1__create_books_table.sql
     *    V2__add_quantity_column.sql
     *    V3__add_isbn_column.sql
     *
     *    These tools maintain a history of executed migrations
     *    and apply pending migrations to the database.
     *
     *    We can use JDBC-based migration tools even when the
     *    application's runtime database operations use R2DBC.
     *
     *
     * 6. IMPORTANT DISTINCTION:
     *
     *    R2DBC is an alternative to JDBC for database connectivity.
     *    It is not a reactive implementation of Hibernate.
     *
     *    JDBC  -> Blocking database connectivity.
     *    R2DBC -> Non-blocking reactive database connectivity.
     *
     *
     * 7. AUTOMATIC PRIMARY KEY GENERATION:
     *
     *    Unlike JPA, Spring Data R2DBC does not use @GeneratedValue
     *    to configure primary key generation.
     *
     *    Instead, we configure automatic ID generation at the
     *    database level using schema.sql.
     *
     *    Example:
     *
     *    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY
     *
     *    By default, Spring Data uses the ID to determine whether
     *    an entity is new when no other new-entity detection
     *    mechanism has been configured.
     *
     *    ID == null -> INSERT operation.
     *    ID != null -> UPDATE operation.
     *
     *    For a newly created entity, we leave the ID as null.
     *
     *    PostgreSQL generates the ID during insertion, and Spring
     *    Data R2DBC retrieves and populates the generated ID
     *    in the saved entity.
     *
     *
     * 8. SPRING DATA R2DBC AUDITING:
     *
     *    Auditing allows Spring Data to automatically maintain
     *    information such as when an entity was created and
     *    when it was last modified.
     *
     *    @CreatedDate:
     *
     *    Populates the timestamp when a new entity is persisted.
     *    Auditing does not modify this field during subsequent updates.
     *
     *    @LastModifiedDate:
     *
     *    Populates the timestamp when an entity is created
     *    or updated, by default.
     *
     *    These annotations are metadata annotations.
     *    They do not execute any logic by themselves.
     *
     *    Therefore, we must enable the auditing infrastructure
     *    using @EnableR2dbcAuditing.
     *
     *
     * 9. HOW AUDITING WORKS INTERNALLY:
     *
     *    @EnableR2dbcAuditing registers the auditing infrastructure,
     *    including the AuditingEntityCallback.
     *
     *    When the publisher returned by bookRepository.save(book)
     *    is subscribed to, Spring Data executes the persistence
     *    pipeline.
     *
     *    The auditing callback is invoked before the entity
     *    is converted into a database record.
     *
     *    It identifies fields annotated with @CreatedDate
     *    and @LastModifiedDate and populates their values
     *    based on whether the entity is new or existing.
     *
     *    Simplified execution flow:
     *
     *    bookRepository.save(book)
     *              |
     *        Subscription
     *              |
     *    AuditingEntityCallback
     *              |
     *    Determine whether the entity is new
     *              |
     *    Populate appropriate timestamp fields
     *              |
     *    Convert entity into database record
     *              |
     *    Execute INSERT or UPDATE query
     *              |
     *    Emit saved entity with populated timestamps
     *
     *    Therefore, timestamps are already populated in the Java
     *    entity before the SQL query is executed.
     *
     *    Auditing does not require explicit setter methods in
     *    this entity. Spring Data's property-access infrastructure
     *    can populate the persistent fields.
     *
     *
     * 10. APPLICATION-LEVEL VS DATABASE-LEVEL TIMESTAMP GENERATION:
     *
     *     There are two ways to automatically generate timestamps.
     *
     *
     *     A. APPLICATION-LEVEL GENERATION:
     *
     *        @CreatedDate
     *        @LastModifiedDate
     *        @EnableR2dbcAuditing
     *
     *        Spring Data generates the timestamps before executing
     *        the SQL query and includes them in the query.
     *
     *        Therefore, the saved Java entity already contains
     *        the generated timestamps.
     *
     *
     *     B. DATABASE-LEVEL GENERATION:
     *
     *        created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
     *        updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
     *
     *        PostgreSQL generates the timestamps during insertion
     *        when the corresponding columns are omitted or DEFAULT
     *        is explicitly specified in the INSERT query.
     *
     *        Explicitly inserting NULL does not trigger the default.
     *
     *        The generated timestamps exist in the database,
     *        but Spring Data R2DBC does not automatically reload
     *        every database-generated column into the Java entity.
     *
     *        Consequently, the timestamps may be present in the
     *        database but remain null in the saved Java entity
     *        and the corresponding API response.
     *
     *
     * 11. WHY IS THE GENERATED ID RETRIEVED BUT NOT THE TIMESTAMPS?
     *
     *     Spring Data R2DBC explicitly supports the retrieval
     *     of database-generated primary keys after insertion.
     *
     *     However, it does not automatically retrieve all other
     *     database-generated column values.
     *
     *     For example, without auditing:
     *
     *     Database record:
     *
     *     id         = 3
     *     created_at = 2026-12-04T18:21:00
     *     updated_at = 2026-12-04T18:21:00
     *
     *     Saved Java entity:
     *
     *     id        = 3
     *     createdAt = null
     *     updatedAt = null
     *
     *     Assuming PostgreSQL defaults generated the timestamps,
     *     the database record contains the correct values.
     *     However, those values have not been retrieved into
     *     the saved Java entity.
     *
     *     We could execute another SELECT query to retrieve
     *     the complete database record.
     *
     *     Alternatively, application-level auditing populates
     *     the timestamps before persistence, avoiding the need
     *     for an additional query solely to retrieve timestamps.
     *
     *
     * 12. DO WE STILL NEED DATABASE-LEVEL TIMESTAMP DEFAULTS?
     *
     *     If all persistence operations are performed through
     *     Spring Data repositories with auditing enabled,
     *     database-level timestamp defaults are not necessary.
     *
     *     However, auditing only applies to supported Spring Data
     *     persistence operations.
     *
     *     It does not intercept:
     *
     *     - SQL scripts executed through data.sql.
     *     - SQL queries manually executed in PostgreSQL.
     *     - Direct SQL operations that bypass auditing callbacks.
     *
     *     Since our application uses data.sql to seed initial
     *     records, it is useful to retain:
     *
     *     created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
     *     updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
     *
     *     Both mechanisms can coexist without conflict.
     *
     *     Repository operations -> Spring Data auditing.
     *     Direct SQL INSERTs    -> PostgreSQL defaults,
     *                              when timestamp columns are omitted.
     *
     *     When Spring Data supplies timestamps in the INSERT query,
     *     PostgreSQL uses those supplied values instead of its defaults.
     *
     *
     *     IMPORTANT:
     *
     *     DEFAULT CURRENT_TIMESTAMP does not automatically update
     *     updated_at when an existing database record is modified.
     *
     *     Spring Data auditing handles this during supported
     *     entity update operations.
     *
     *     When updating an entity, we must also preserve the existing
     *     createdAt value. Auditing does not restore a creation timestamp
     *     that has been lost while constructing the updated entity.
     *
     *
     * 13. ENTITY-TO-DTO TIMESTAMP MAPPING:
     *
     *     Even if auditing successfully populates the timestamps
     *     in the Book entity, they must be explicitly mapped
     *     when converting the entity into a BookDTO.
     *
     *     Example:
     *
     *     BookDTO.builder()
     *            .id(book.getId())
     *            .title(book.getTitle())
     *            .author(book.getAuthor())
     *            .price(book.getPrice())
     *            .createdAt(book.getCreatedAt())
     *            .updatedAt(book.getUpdatedAt())
     *            .build();
     *
     *     Otherwise, the timestamp fields in the response DTO
     *     will remain null despite being populated in the entity.
     *
     *
     * 14. SPRING DATA R2DBC PROPERTY-ACCESS INFRASTRUCTURE:
     *
     *     Spring Data R2DBC uses its own object-relational mapping
     *     and persistent property-access infrastructure.
     *
     *     By default, it uses field-based access, allowing it to
     *     directly read and modify mutable entity fields without
     *     requiring explicit getter or setter methods.
     *
     *     Depending on the entity and runtime environment,
     *     Spring Data can use generated property accessors,
     *     MethodHandles or reflection to access entity fields.
     *
     *     This is why Spring Data can populate the generated ID
     *     and auditing timestamps even though our Book entity
     *     does not have @Setter.
     *
     *
     *     Conceptually, Spring Data performs the equivalent of:
     *
     *     book.id = generatedId;
     *     book.createdAt = currentTime;
     *     book.updatedAt = currentTime;
     *
     *     The above is a conceptual representation, not the actual
     *     internal implementation of Spring Data.
     *
     *
     *     IS FIELD ACCESS LIMITED TO ANNOTATED FIELDS?
     *
     *     No.
     *
     *     Consider the following fields:
     *
     *     String title;
     *     String author;
     *     Double price;
     *
     *     These fields do not have any Spring Data annotations.
     *     However, Spring Data recognizes them as persistent fields
     *     and can populate them while retrieving records from
     *     the database using constructor-based mapping or
     *     property-access infrastructure.
     *
     *     @Id, @CreatedDate and @LastModifiedDate identify fields
     *     that require special persistence or auditing behaviour.
     *
     *     These annotations determine which fields should receive
     *     the generated values, while Spring Data's property-access
     *     infrastructure determines how those values are assigned.
     *
     *
     * 15. DEFAULT NAMING STRATEGY:
     *
     *     Spring Data R2DBC uses a default NamingStrategy that
     *     converts camelCase Java field names into snake_case
     *     database column names.
     *
     *     Java Field          Database Column
     *     -----------------------------------
     *     id                  id
     *     title               title
     *     author              author
     *     price               price
     *     createdAt           created_at
     *     updatedAt           updated_at
     *     authorName          author_name
     *     totalBookCount      total_book_count
     *
     *     Therefore, we do not need to explicitly define column
     *     mappings when following the default naming convention.
     *
     *     The mapping between createdAt and created_at is not
     *     performed because of the @CreatedDate annotation.
     *
     *     Similarly, the mapping between updatedAt and updated_at
     *     is not performed because of @LastModifiedDate.
     *
     *     These mappings are determined by the NamingStrategy.
     *
     *
     *     EXPLICIT COLUMN MAPPING:
     *
     *     If the database column name differs from the default
     *     naming convention, we can explicitly define the mapping
     *     using the @Column annotation.
     *
     *     Example:
     *
     *     @Column("creation_timestamp")
     *     LocalDateTime createdAt;
     *
     *     Import:
     *
     *     org.springframework.data.relational.core.mapping.Column
     *
     *     Spring Data will now map createdAt to creation_timestamp
     *     instead of the default created_at column.
     *
     *     @Column overrides the default NamingStrategy for
     *     the corresponding field.
     *
     *
     *     CAN WE COMBINE @Column AND AUDITING ANNOTATIONS?
     *
     *     Yes.
     *
     *     Example:
     *
     *     @CreatedDate
     *     @Column("creation_timestamp")
     *     LocalDateTime createdAt;
     *
     *     @LastModifiedDate
     *     @Column("modification_timestamp")
     *     LocalDateTime updatedAt;
     *
     *     Both annotations have independent responsibilities.
     *
     *     @CreatedDate and @LastModifiedDate configure auditing.
     *     @Column configures the database column mapping.
     *
     *
     * 16. NAMING STRATEGY VS AUDITING VS PROPERTY ACCESS:
     *
     *     These are three independent mechanisms provided by
     *     Spring Data.
     *
     *
     *     A. NAMING STRATEGY:
     *
     *        Determines WHERE the value is stored in the database.
     *
     *        Example:
     *
     *        createdAt -> created_at
     *
     *
     *     B. AUDITING:
     *
     *        Determines WHAT timestamp value is generated
     *        and WHEN it is generated.
     *
     *        Example:
     *
     *        @CreatedDate      -> Timestamp during creation.
     *        @LastModifiedDate -> Timestamp during creation or update.
     *
     *
     *     C. PROPERTY ACCESS:
     *
     *        Determines HOW the value is assigned to or retrieved
     *        from the Java entity.
     *
     *        Explicit setters are not required when Spring Data
     *        uses field-based access.
     *
     *
     *     COMBINED EXECUTION FLOW:
     *
     *     bookRepository.save(book)
     *                |
     *                v
     *     AuditingEntityCallback
     *     Determines the timestamp values
     *                |
     *                v
     *     Property Access
     *     Populates createdAt and updatedAt in the Java entity
     *                |
     *                v
     *     Object-Relational Mapping
     *     Uses column names resolved by the NamingStrategy
     *     createdAt -> created_at
     *     updatedAt -> updated_at
     *                |
     *                v
     *     Execute INSERT or UPDATE query
     *                |
     *                v
     *     PostgreSQL
     *
     *
     *     SUMMARY:
     *
     *     @Table              -> Maps entity to database table.
     *     @Column             -> Explicitly maps field to column.
     *     NamingStrategy      -> Determines default column names.
     *     Property Access     -> Reads and writes entity fields.
     *     @Id                 -> Identifies primary key field.
     *     @CreatedDate        -> Identifies creation timestamp field.
     *     @LastModifiedDate   -> Identifies modification timestamp field.
     *     @EnableR2dbcAuditing -> Activates auditing infrastructure.
     *
     *
     *     Even without @CreatedDate and @LastModifiedDate,
     *     Spring Data R2DBC would correctly map createdAt and
     *     updatedAt to created_at and updated_at respectively.
     *
     *     However, without auditing, their timestamp values
     *     would not be automatically generated by Spring Data.
     *
     */
}