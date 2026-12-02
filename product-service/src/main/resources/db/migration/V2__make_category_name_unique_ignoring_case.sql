-- The V1 constraint treats "Books" and "books" as different names.
-- A unique index on lower(name) enforces the same rule the service checks (case insensitive).
-- This fails if existing rows already differ only by case. Clean those rows first.
ALTER TABLE category DROP CONSTRAINT uk_category_name;

CREATE UNIQUE INDEX uk_category_name_lower ON category (lower(name));
