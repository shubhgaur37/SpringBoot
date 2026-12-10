-- Initialize authors corresponding to the existing books
-- in BookStoreDB.

INSERT INTO authors (author_name, author_description)
VALUES
    ('James Clear', 'Author of Atomic Habits and writer on habit formation.'),

    ('Cal Newport', 'Author of Deep Work and writer on productivity.'),

    ('Robert C. Martin', 'Software engineer and author of Clean Code.')

ON CONFLICT (author_name) DO NOTHING;


-- Initialize author-book relationships.
--
-- Assuming the existing book IDs in BookStoreDB are:
--
-- 1 -> Atomic Habits
-- 2 -> Deep Work
-- 3 -> Clean Code
--
-- Author IDs are retrieved dynamically rather than hardcoded.

INSERT INTO author_books (author_id, book_id)
SELECT id, 1
FROM authors
WHERE author_name = 'James Clear'
ON CONFLICT (author_id, book_id) DO NOTHING;


INSERT INTO author_books (author_id, book_id)
SELECT id, 2
FROM authors
WHERE author_name = 'Cal Newport'
ON CONFLICT (author_id, book_id) DO NOTHING;


INSERT INTO author_books (author_id, book_id)
SELECT id, 3
FROM authors
WHERE author_name = 'Robert C. Martin'
ON CONFLICT (author_id, book_id) DO NOTHING;