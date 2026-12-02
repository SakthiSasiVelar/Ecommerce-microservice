# Concepts

Short notes with a likely interview question for each.

## DTOs instead of entities
Controllers accept and return records (`CategoryRequest`, `CategoryResponse`), never entities. This keeps the API stable when the table changes and avoids leaking fields or lazy loading problems into JSON. MapStruct generates the mapping code at compile time, so there is no reflection cost.
**Interview:** Why not return JPA entities from a controller?

## Dirty checking
Inside a `@Transactional` method, an entity loaded from the database is "managed". When a setter changes it, Hibernate compares it with the snapshot taken at load time and issues an `UPDATE` on flush, so `CategoryService.update` never calls `save()`.
**Interview:** Why does an update work without calling `save()` inside a transaction?

## `readOnly = true` on the service class
The class is `@Transactional(readOnly = true)` and write methods override it with `@Transactional`. Read only transactions skip dirty checking work and signal intent. Methods inherit the class level setting, so a forgotten annotation fails safe.
**Interview:** What does `readOnly = true` actually change?

## Flyway with `ddl-auto=validate`
Flyway owns the schema (`db/migration/V1__...sql`), Hibernate only checks that entities match the tables at startup. Schema changes are versioned and repeatable on every environment, and a mismatch fails fast.
**Interview:** Why not use `ddl-auto=update` in production?

## `open-in-view=false`
By default Spring keeps the persistence context open until the HTTP response is written, which allows lazy loading in controllers and hides N+1 queries. Turning it off forces data loading to happen inside the service layer.
**Interview:** What is open-in-view and why disable it?

## JPA auditing
`@EnableJpaAuditing` plus `@CreatedDate`, `@LastModifiedDate` and `@CreatedBy` on a `@MappedSuperclass` fills audit columns automatically. `createdBy` comes from an `AuditorAware` bean that reads the `X-User-Id` header.
**Interview:** What is a `@MappedSuperclass` and how does it differ from `@Inheritance`?

## Custom page response
`Page<T>` from Spring Data is not meant to be a stable JSON contract. `PageResponse` exposes only content, page, size, totalElements and totalPages.
**Interview:** How does `Pageable` turn into SQL (`LIMIT`, `OFFSET`, `ORDER BY`) and what is the cost of a large offset?

## Functional unique index
`CREATE UNIQUE INDEX ... ON category (lower(name))` makes Postgres enforce uniqueness on the lowercased value, so "Books" and "books" collide. A service level check gives a friendly message but is not atomic, the index is the real guarantee.
**Interview:** How do you enforce case insensitive uniqueness, and why is an `exists` check before insert not enough?

## Catch-all exception handler
`@ExceptionHandler(Exception.class)` returns a safe 500 with no internal detail, and logs the real error. It must not swallow Spring's own 400, 404, 405 and 415 errors, so framework exceptions keep their own status.
**Interview:** What goes wrong with a naive catch-all handler?

## Many-to-one, owning side and LAZY
`Product.category` is a `@ManyToOne` and `product.category_id` holds the foreign key, so Product is the owning side: only changes made there are written to the database. A `@OneToMany(mappedBy = "category")` on Category would be the inverse side, a read-only mirror. `@ManyToOne` is EAGER by default, so it is set to `LAZY` explicitly.
**Interview:** What is the owning side of a relationship, and what does `mappedBy` mean?

## Entity graph
`@EntityGraph(attributePaths = "category")` on `findWithCategoryById` and on the search `findAll` loads the category in the same SELECT with a join. Without it, a page of 20 products could run 20 extra queries for category names (N+1). Unlike `JOIN FETCH` in JPQL, it can be added to derived and inherited methods.
**Interview:** How do you fix N+1, and when do you choose an entity graph over `JOIN FETCH`?

## PUT versus PATCH
`PUT /products/{id}` takes the full `ProductRequest` and replaces every field. `PATCH /products/{id}` takes `ProductPatchRequest`, where a missing field means "unchanged". PUT is idempotent by definition. This PATCH is too, because it sets values, but a PATCH like "add 5 to stock" would not be.
**Interview:** What is the difference between PUT and PATCH, and which is idempotent?

## Derived query, JPQL and Specification
The same product search exists three ways in `ProductRepository`. A derived query is built from the method name, JPQL is written by hand in `@Query`, and a Specification is built in code with the Criteria API. The first two need every parameter. The Specification adds only the filters the client sent, which is why `GET /products` uses it.
**Interview:** When does a derived query stop being a good idea, and how do you build a search with optional filters?

## Custom and composed constraints
`@ValidPriceRange` is a custom class-level constraint with its own `ConstraintValidator`, because comparing two fields (min and max price) cannot be done on one field. `@ValidPrice` is a composed constraint: it bundles `@DecimalMin` and `@Digits`, so the price rules exist in one place.
**Interview:** How do you validate a rule that involves two fields?

## Soft delete with `@SQLRestriction`
`DELETE /products/{id}` sets `deleted = true` instead of removing the row. `@SQLRestriction("deleted = false")` makes Hibernate add that condition to every query and lookup by id. Native SQL is not changed by it, which `existsByCategoryIdIncludingDeleted` relies on. Reviews are hard deleted for contrast.
**Interview:** What are the costs of soft delete (unique constraints, foreign keys, queries that forget the filter)?

## Optimistic locking with `@Version`
`Product.version` goes up on every update, and Hibernate adds `WHERE version = ?` to the UPDATE. If another transaction changed the row in between, zero rows match, Hibernate throws, and the API returns 409. No database locks are held while the user thinks.
**Interview:** Optimistic versus pessimistic locking: how does each work, and when do you choose which?

## Ownership check that returns 404
Address queries are `findByIdAndUserId(id, userId)`, with the user taken from the `X-User-Id` header and never from the URL or body. Another user's address is therefore "not found", the same as a missing one. A 403 would confirm that the id exists, which leaks information (an IDOR hint).
**Interview:** How do you stop one user from reading another user's data by changing an id in the URL?

## `@Enumerated(EnumType.STRING)`
`User.role` is stored as the text `USER` or `ADMIN`. The default, `ORDINAL`, stores 0 or 1, so adding a value in the middle of the enum silently changes the meaning of existing rows.
**Interview:** Why is `EnumType.ORDINAL` dangerous?
