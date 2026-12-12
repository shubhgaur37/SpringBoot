
INSERT INTO authors (author_name, author_description)
VALUES
    ('James Clear', 'Author of Atomic Habits and writer on habit formation.'),

    ('Cal Newport', 'Author of Deep Work and writer on productivity.'),

    ('Robert C. Martin', 'Software engineer and author of Clean Code.')

ON CONFLICT (author_name) DO NOTHING;

-- Seed mappings assume BookstoreDB book IDs 1–3.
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
