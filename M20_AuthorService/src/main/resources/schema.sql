CREATE TABLE IF NOT EXISTS authors (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    author_name VARCHAR(255) NOT NULL UNIQUE,
    author_description TEXT
);

-- book_id belongs to BookstoreDB; only author_id has a local foreign key.
CREATE TABLE IF NOT EXISTS author_books (
    author_id BIGINT NOT NULL,
    book_id BIGINT NOT NULL,

    PRIMARY KEY (author_id, book_id),

    FOREIGN KEY (author_id) REFERENCES authors(id)
        ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_author_books_book_author
    ON author_books (book_id, author_id);
