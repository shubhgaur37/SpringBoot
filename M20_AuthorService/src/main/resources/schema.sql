-- Stores author information.
CREATE TABLE IF NOT EXISTS authors (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    author_name VARCHAR(255) NOT NULL UNIQUE,
    author_description TEXT
);


-- Junction table representing the many-to-many relationship
-- between authors and books.
--
-- book_id refers to a book in BookStoreDB.
-- Since it belongs to a separate database, we cannot define
-- a foreign key constraint on book_id.
CREATE TABLE IF NOT EXISTS author_books (
    author_id BIGINT NOT NULL,
    book_id BIGINT NOT NULL,

    PRIMARY KEY (author_id, book_id),

    FOREIGN KEY (author_id) REFERENCES authors(id)
        ON DELETE CASCADE
);


-- Reverse composite index for efficient Book -> Author lookups.
--
-- The primary key already provides an index on
-- (author_id, book_id) for Author -> Book lookups.
CREATE INDEX IF NOT EXISTS idx_author_books_book_author
    ON author_books (book_id, author_id);

