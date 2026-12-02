# Interview guide

One section per change. Each has: what and why, how it works, interview scenarios with model answers, and known gaps.
Short concept notes live in [concepts.md](concepts.md). This file is the detailed version.

## How to answer so the interviewer is convinced

Use the same five steps every time. It sounds structured without sounding rehearsed.

1. **Direct answer** in one sentence. Do not start with history.
2. **Mechanism**: what happens underneath. This is what separates "used it" from "understands it".
3. **Trade-off**: what it costs, and when you would choose the opposite.
4. **Example from your project**: "In my product-service I did X because Y."
5. **Scale**: "At larger scale I would change Z." Shows you know where the design stops working.

Habits that help: say "I verified this by..." when true, say "I have not tried that, but I would expect..." when not, and name a weakness of your own code before being asked.

---

## Change 1: Project structure, one database per service

**What and why.** Each service is its own Gradle project with its own database. No shared code, entities or tables. The alternative is a shared library and shared schema, which is faster to build but couples every team and every release.

**How it works.** Services own their data and expose it only through APIs or events. Another service never runs SQL against your tables. Contracts (events) are duplicated per service on purpose.

**Q: Why a database per service?**
Say: "So each service can change its schema, scale and deploy independently. If two services share a table, any column change becomes a coordinated release, and you have a distributed monolith. The cost is that I lose joins and ACID transactions across services. In this project I handle that with a choreography saga and a transactional outbox, which gives eventual consistency instead." Example: order-service and product-service never touch each other's tables, they exchange `order.created` and `stock.reserved` events.

**Q: Locally you run one Postgres container. Is that not shared?**
Say: "It is one server with four separate databases, a local convenience. Each service connects to its own database with its own credentials in a real setup. In production I would use separate instances for the services that matter, so one noisy service cannot starve the others, and the blast radius of a failure is smaller."

**Follow-up trap: "How do you query across services then?"**
Say: "API composition at the gateway or a BFF, or a read model built from events (CQRS). I would not replicate a shared database."

**Known gaps.** Shared event contracts are copied, so they can drift. Schema Registry (Avro) in a later phase solves that.

---

## Change 2: Postgres in Docker Compose

**What and why.** [docker-compose.yml](../docker-compose.yml) runs Postgres 17 with a healthcheck, a named volume, an init script, a localhost-only port, and the password read from `.env` or your shell (see Change 13). Alternative: install Postgres on the laptop. Docker gives the same version everywhere and is disposable.

**How it works.**
- **Healthcheck** (`pg_isready`): Docker marks the container healthy only when Postgres accepts connections. `docker compose up --wait` and `depends_on: condition: service_healthy` use it. Plain `depends_on` only waits for the container to start, not for the database to be ready.
- **Named volume** keeps data when the container is recreated. A bind mount ties data to a host path and has permission issues on some systems.
- **Init scripts** in `/docker-entrypoint-initdb.d` run only when the data directory is empty. That is why changing `POSTGRES_PASSWORD` later does nothing until you run `docker compose down -v`. I hit exactly this while testing.
- **`127.0.0.1:5434:5432`** publishes the port to the laptop only, not the network. Host port 5434 avoids a clash with a Postgres already on 5432.
- **`${POSTGRES_PASSWORD:?message}`** makes compose fail fast if the variable is missing, so there is no default password to forget.

**Q: Why not use `depends_on` alone?**
Say: "It controls start order, not readiness. A service can start before Postgres accepts connections and crash. With a healthcheck and `condition: service_healthy` the service starts only when the database is really ready. Applications should still retry connections, because in production there is no compose file to order startup."

**Q: How do you handle secrets here?**
Say: "Nothing secret is in a file. The password comes from an environment variable that I export in my shell, and compose refuses to start without it. That is fine locally. Environment variables are still visible in `docker inspect` and process listings, so in production I would use Docker or Kubernetes secrets, or a secrets manager such as Vault or AWS Secrets Manager. Kubernetes Secrets are only base64, not encrypted, unless you enable encryption at rest."

**Q: Data disappeared after `docker compose down -v`. Why?**
Say: "`-v` removes named volumes. Without it, `down` keeps the volume and the data survives. This is also how I reset the password during testing."

**Known gaps.** Postgres runs as the superuser `postgres`. A real setup creates a per-service role with only the privileges it needs.

---

## Change 3: Layered architecture, DTO records and MapStruct

**What and why.** Controller handles HTTP only, service holds business rules, repository talks to the database, entities never leave the service. DTOs are records, mapped with MapStruct. Alternative: return entities directly, which is less code but ties the API to the table.

**How it works.**
- **Records** are immutable and give `equals`, `hashCode` and `toString` for free. Jackson can build them directly.
- **MapStruct** generates the mapper implementation at compile time (look in `build/generated/sources/annotationProcessor`). No reflection, type errors show at compile time, and the generated code is plain Java you can read.
- **Separate request and response DTOs** mean the client cannot set `id`, `createdBy` or `createdAt`. That blocks mass assignment.

**Q: Why not return the entity from the controller?**
Say: "Four reasons. It leaks internal fields. A schema change silently changes the API. Lazy associations can throw `LazyInitializationException` or trigger N+1 queries during serialization, and bidirectional relations can loop forever. And a request body bound straight to an entity lets a client set fields like `id` or `createdBy`. DTOs fix all four." Example: `CategoryRequest` has only `name` and `description`, so audit fields cannot be forged.

**Q: MapStruct versus ModelMapper or manual mapping?**
Say: "MapStruct generates code at build time, so it is fast and mistakes fail the build. ModelMapper maps by reflection at runtime and fails late. Manual mapping is explicit but repetitive and easy to forget a field. For a handful of fields I would still write manual mapping, MapStruct pays off as DTOs grow."

**Q: Why constructor injection?**
Say: "Dependencies are final, the object is never half built, tests can create it with plain `new` and mocks, and a circular dependency fails at startup instead of hiding. Field `@Autowired` hides dependencies and needs reflection or Spring to test."

**Known gaps.** Nested mapping is now done with explicit `@Mapping` in `ProductMapper` (`category.id`, `category.name`), see Change 18.

---

## Change 4: JPA entity, Hibernate and auditing base class

**What and why.** `Category` is an `@Entity` extending `AuditableEntity` (a `@MappedSuperclass`) that adds `createdAt`, `updatedAt`, `createdBy`. Spring Data JPA gives `CategoryRepository` with no implementation code.

**How it works.**
- **Persistence context** is Hibernate's first-level cache inside a transaction. Loading the same id twice returns the same object and runs one query.
- **Entity states:** transient (new, not tracked), managed (tracked), detached (was managed, session closed), removed.
- **`save()`** in Spring Data calls `persist` when the entity is new (id is null) and `merge` otherwise. `merge` loads the row, copies state onto it, and returns a managed copy, so it costs an extra `SELECT`.
- **`@MappedSuperclass`** has no table of its own. Its fields become columns in each child's table. It cannot be queried or used as a relationship target. `@Inheritance` creates a real entity hierarchy and is a different tool.
- **Auditing:** `AuditingEntityListener` hooks into `@PrePersist` and `@PreUpdate`. `@CreatedBy` asks the `AuditorAware` bean, which here reads the `X-User-Id` header.
- **`protected` no-arg constructor:** JPA needs one to instantiate the entity by reflection. Making it protected stops application code from creating empty objects.
- **`GenerationType.IDENTITY`** lets the database assign the id. Hibernate must run the `INSERT` immediately to learn the id, which disables JDBC insert batching. `SEQUENCE` fetches ids in blocks and allows batching.

**Q: What are the entity lifecycle states?**
Say: "Transient is a plain object Hibernate does not know. Managed is tracked in the persistence context, so changes are detected. Detached was managed but its session closed, so changes are ignored until you `merge`. Removed is scheduled for deletion on flush." Example: in `CategoryService.update` the entity is managed because it was loaded inside a transaction.

**Q: Difference between `persist` and `merge`?**
Say: "`persist` makes a new instance managed, the same object. `merge` copies a possibly detached object's state onto a managed instance and returns that other instance, so you must use the return value. Spring Data's `save` picks one based on whether the entity is new." Trap: people keep using the object they passed to `merge`, which is still detached.

**Q: Why not Lombok `@Data` on entities?**
Say: "It generates `equals`, `hashCode` and `toString` over all fields. That can trigger lazy loading, loop forever on bidirectional relations, and break hash sets when a generated id changes after save. I write explicit getters, and when I need `equals` I base it on the id with care." Example: this project uses explicit getters and no Lombok.

**Q: IDENTITY or SEQUENCE?**
Say: "IDENTITY is simple but forces an immediate insert per row, so batch inserts do not work. SEQUENCE lets Hibernate pre-allocate ids and batch. For bulk loading I would switch to SEQUENCE. For this small CRUD, IDENTITY is fine."

**Known gaps.** `createdBy` comes from a header the service trusts. That is safe only because the service sits behind the gateway on an internal network. Never expose it directly.

---

## Change 5: Flyway with `ddl-auto=validate`

**What and why.** The schema lives in [V1__create_category_table.sql](../product-service/src/main/resources/db/migration/V1__create_category_table.sql). Hibernate only checks that entities match. Alternative `ddl-auto=update` lets Hibernate alter tables, which is convenient and dangerous.

**How it works.**
- At startup Flyway reads `db/migration`, compares with the `flyway_schema_history` table, and applies pending versions in order inside a transaction.
- It stores a **checksum** of each applied file. If you edit an applied migration, startup fails. You fix forward with a new version.
- With several instances starting together, Flyway takes a database lock so only one applies migrations.
- Flyway runs before Hibernate. Then `validate` compares entities to the real schema and fails fast on a mismatch.
- Flyway cannot create the database it connects to, which is why the init SQL creates the databases.

**Q: Why not `ddl-auto=update` in production?**
Say: "It has no history, cannot rename or drop, may guess wrong, differs between environments, and runs with whatever the app user can do. Flyway gives versioned, reviewed, repeatable changes that behave the same in every environment, and I can see exactly which version a database is on. I use `validate` so a mismatch between code and schema fails at startup instead of at the first query."

**Q: A migration is already applied in production and has a mistake. What now?**
Say: "I never edit it, because the checksum would fail. I add a new migration that corrects it. `flyway repair` is only for fixing the history of a migration that failed, not for hiding an edit."

**Q: How do you make schema changes with zero downtime?**
Say: "Expand and contract. First release adds the new column as nullable and the code writes both. Backfill. Next release reads the new column. A later release drops the old one. Each step is backward compatible, so old and new app versions can run together during a rolling deploy."

**Q: Two instances start at once. Do migrations run twice?**
Say: "No. Flyway locks, so one instance migrates and the other waits and then sees the schema is current."

**Known gaps.** Boot 4 moved auto-configuration into modules, so this project uses `spring-boot-starter-flyway` plus `flyway-database-postgresql`. I confirmed the migration applies by starting the app and listing the tables. I did not test what happens with `flyway-core` alone.

---

## Change 6: Transactions, `readOnly`, dirty checking, early flush

**What and why.** [CategoryService](../product-service/src/main/java/com/learn/product/service/CategoryService.java) is `@Transactional(readOnly = true)` at class level and write methods add `@Transactional`. `update` changes the entity and never calls `save()`.

**How it works.**
- `@Transactional` works through a **proxy**. The proxy opens the transaction, calls your method, then commits or rolls back.
- **Self-invocation pitfall:** calling a `@Transactional` method from another method in the same class bypasses the proxy, so no transaction starts.
- **Rollback rule:** by default only unchecked exceptions (`RuntimeException`, `Error`) roll back. Checked exceptions commit unless you set `rollbackFor`.
- **Dirty checking:** Hibernate keeps a snapshot of each managed entity. At flush it compares and writes an `UPDATE` for changes.
- **Flush** happens at commit, before a query that touches the same tables (auto mode), or when you call `flush()`.
- **`readOnly = true`:** Spring tells Hibernate to use manual flush mode and hints the driver, so there is no dirty checking cost and accidental writes are ignored.
- In `update` I call `flush()` before mapping the response. `@LastModifiedDate` is set during flush, and without it the response showed the old `updatedAt`. I found this by testing with curl.

**Q: Why does the update work without `save()`?**
Say: "The entity was loaded inside a transaction, so it is managed. When I change it, Hibernate sees the difference from its snapshot and issues the `UPDATE` at commit. Calling `save()` would be redundant." Trap: outside a transaction the entity is detached, so the change is silently lost.

**Q: What does `readOnly = true` do?**
Say: "It marks the transaction as read only. Spring sets Hibernate's flush mode to manual, so no dirty checking, and it hints the database driver, which some databases use to route to replicas. It is also documentation of intent. It does not stop the database from being written in every case, so it is an optimization and signal, not security."

**Q: When does `@Transactional` not work?**
Say: "Three cases. Self-invocation inside the same class, because the proxy is bypassed. Private methods, which a proxy cannot intercept. And exceptions that do not trigger rollback, such as a checked exception, unless `rollbackFor` is set." Example: all transactional methods here are public and called from the controller, so they go through the proxy.

**Q: Explain propagation `REQUIRED` versus `REQUIRES_NEW`.**
Say: "`REQUIRED` joins the existing transaction or starts one. `REQUIRES_NEW` suspends the current one and starts an independent one, so it can commit or roll back separately. I would use it for something that must be saved even if the caller fails, such as an audit log entry." Trap: `REQUIRES_NEW` holds two connections at once, which can exhaust the pool.

**Known gaps.** Calling `flush()` just to fill `updatedAt` is a trade-off. An alternative is to return the entity after commit through a separate read.

---

## Change 7: REST design, validation and error handling

**What and why.** Status codes: 201 with `Location` on create, 200 on read and update, 204 on delete, 400 invalid input, 404 missing, 409 duplicate. `@Valid` checks request bodies. `GlobalExceptionHandler` returns one error shape: `timestamp`, `status`, `message`, `path`, `correlationId`.

**How it works.**
- `@Valid` triggers Bean Validation before the controller body runs. A failure throws `MethodArgumentNotValidException`, which the `@RestControllerAdvice` turns into a 400.
- `@RestControllerAdvice` is `@ControllerAdvice` plus `@ResponseBody`, applied to all controllers.
- Duplicate names are checked in the service (`existsByNameIgnoreCase`) for a friendly message. The unique constraint in the database is the real guard.

**Q: PUT versus PATCH? Which are idempotent?**
Say: "PUT replaces the whole resource, PATCH changes part of it. PUT and DELETE are idempotent, calling them repeatedly leaves the same state. POST is not, and PATCH depends on how it is defined. That is why `POST /orders` needs an `Idempotency-Key`." 

**Q: 400, 404 or 409 for a duplicate name?**
Say: "409 Conflict, because the request is valid but conflicts with current state. 400 is for malformed or invalid input. Some teams use 422 for semantic validation. The important part is to be consistent and document it."

**Q: Two requests create the same category at the same moment. What happens?**
Say: "Checking existence and then inserting is not atomic, so both could pass the check. The unique constraint makes the database reject the second insert with `DataIntegrityViolationException`, and my handler maps that to 409. The check gives a nice message, the constraint gives the guarantee. Never rely on the application check alone." Example: both exist in this project.

**Q: Why return `Location` on 201?**
Say: "It tells the client the URI of the new resource, which is part of REST and lets clients follow it without guessing the id format."

**Q: Why validate in the DTO and also constrain the database?**
Say: "Defence in depth. DTO validation gives fast, readable errors at the edge. Database constraints protect against bugs, other writers and race conditions. They protect different things."

**Known gaps.**
- The case insensitive unique index and the catch-all handler were added later, see Change 12.
- `correlationId` is read from a request header and is `null` until the gateway adds it.

---

## Change 8: Pagination

**What and why.** `GET /categories` takes `page`, `size`, `sort` and returns `PageResponse`. Without pagination one request could return the whole table.

**How it works.**
- `Pageable` becomes `ORDER BY ... LIMIT ... OFFSET ...`.
- `Page` also runs a `SELECT count(*)` for `totalElements`, so each page costs two queries. `Slice` skips the count and only knows if there is a next page.
- Spring Data caps `size` at 2000 by default (`spring.data.web.pageable.max-page-size`), and `@PageableDefault` sets our default of 20 sorted by name.
- Returning Spring's `Page` directly would expose a JSON shape that Spring does not promise to keep, so `PageResponse` is our own contract.

**Q: What is the problem with offset pagination?**
Say: "The database still walks and discards all the skipped rows, so deep pages get slower. If rows are inserted while paging, items can repeat or be skipped. For large or fast changing data I would use keyset pagination: `WHERE id > :lastId ORDER BY id LIMIT n`, which uses the index and stays stable."

**Q: `Page` or `Slice`?**
Say: "`Page` when the UI needs total counts. `Slice` for infinite scroll, because it avoids the extra count query, which is expensive on big tables."

---

## Change 9: `open-in-view=false`

**What and why.** Spring Boot defaults to keeping the Hibernate session open until the response is written. I turned it off in [application.yml](../product-service/src/main/resources/application.yml).

**How it works.** With it on, lazy loading works in controllers and during JSON serialization, so queries run outside any service transaction and N+1 problems stay hidden. With it off, touching a lazy field outside a transaction throws `LazyInitializationException`, which forces you to load what you need in the service.

**Q: What is open-in-view and why disable it?**
Say: "It keeps the persistence context open for the whole web request. It is convenient but holds a database connection longer, allows hidden queries during serialization, and hides N+1. I disable it so data access happens only inside the service layer, and I return DTOs built from fully loaded data." Trap: turning it off exposes existing lazy loading bugs. That is good, but expect failures.

**Q: How do you fix `LazyInitializationException` properly?**
Say: "Not with EAGER fetching, which causes over-fetching everywhere. I fetch what the use case needs: `JOIN FETCH`, `@EntityGraph`, or a DTO projection."

---

## Change 10: Testing strategy

**What and why.** Four test types, from fast to slow:
- `CategoryServiceTest`: Mockito, no Spring, milliseconds.
- `CategoryControllerTest`: `@WebMvcTest`, loads only the web layer, service mocked.
- `CategoryRepositoryTest`: `@DataJpaTest` on a real Postgres via Testcontainers.
- `ProductServiceApplicationTests`: `@SpringBootTest`, the whole stack including Flyway.

**How it works.**
- Slice tests load only part of the context, so they start faster. `@Configuration` classes are not scanned in slices, which is why the repository test imports `JpaAuditingConfig` explicitly.
- `@DataJpaTest` wraps each test in a transaction that is rolled back, and normally swaps in an in-memory database. `replace = NONE` keeps the real container.
- `@ServiceConnection` reads the container's host, port and credentials and configures the datasource automatically.
- The full test proves that Flyway migrations plus `ddl-auto=validate` plus entities all agree. A mock cannot prove that.

**Q: Why Testcontainers instead of H2?**
Say: "H2 is not Postgres. SQL dialect, constraint behavior, case sensitivity and identity syntax differ, so tests can pass on H2 and fail in production. Testcontainers runs the real database, so my Flyway scripts and queries are tested as they will run. The cost is that Docker is needed and tests are slower, which I reduce by sharing one container and keeping most tests as fast unit tests." Example: the full-stack test here applies the real migration to real Postgres.

**Q: Unit versus integration test, and what is a slice test?**
Say: "Unit tests check one class in isolation with mocks and run in milliseconds. Integration tests check that parts work together against real infrastructure. A slice test is in between, it loads just one layer of Spring. I keep many unit tests, fewer slice tests, and a few full tests, the test pyramid."

**Q: What do you mock and what not?**
Say: "I mock boundaries, like the repository in the service test. I do not mock the thing under test, and I avoid mocking the database in repository tests, since that proves nothing."

**Known gaps.** Optimistic locking now has a repository test (Change 22). Idempotent consumers, outbox and saga tests arrive with their phases.

---

## Change 11: Configuration, profiles and operations

**What and why.** [application.yml](../product-service/src/main/resources/application.yml) holds defaults for local runs and `application-docker.yml` overrides the database host. Actuator exposes `health` with liveness and readiness probes. Graceful shutdown is on.

**How it works.**
- `${DB_URL:default}` reads an environment variable with a fallback. Spring's relaxed binding also maps `SPRING_DATASOURCE_URL` to `spring.datasource.url`, which is how Kubernetes will inject config later.
- `DB_PASSWORD` has no default, so the app refuses to start without it.
- SQL logging (`org.hibernate.SQL` and bind logging) is on in the default profile and off in `docker`.
- **Liveness** answers "should this container be restarted?". **Readiness** answers "should it receive traffic?". A service can be alive but not ready, for example while it warms up or its database is down.
- **Graceful shutdown:** the server stops accepting new requests and gives in-flight ones up to 20 seconds to finish.

**Q: Liveness versus readiness?**
Say: "Liveness failing makes the platform restart the container, so it should only check that the process is not stuck. Readiness failing removes the pod from the load balancer without restarting it. If I put a database check in liveness, a database outage would restart every pod and make things worse." 

**Q: Why graceful shutdown?**
Say: "During a rolling deploy, in-flight requests would otherwise be cut off and fail. With graceful shutdown, the instance stops taking new traffic, finishes current requests, then exits. In Kubernetes I pair it with a `preStop` sleep so the load balancer stops sending traffic first."

**Q: Why log SQL in dev but not in docker?**
Say: "It helps me see N+1 and wrong queries while developing. In deployed environments it is noisy, costs performance, and bind logging can leak data into logs."

---

## Change 12: Case insensitive uniqueness and a safe catch-all handler

**What and why.** Two weaknesses were fixed.
1. The V1 unique constraint compared names exactly, but the service compared them ignoring case. [V2__make_category_name_unique_ignoring_case.sql](../product-service/src/main/resources/db/migration/V2__make_category_name_unique_ignoring_case.sql) drops that constraint and creates `UNIQUE INDEX ... ON category (lower(name))`. The database now enforces the same rule as the service.
2. `GlobalExceptionHandler` now has a catch-all `Exception` handler, so any unexpected error returns our standard JSON with a generic message, and the real stack trace goes to the log.

The alternative for (1) was a `citext` column or a normalised `name_lower` column. A functional index needs no extension and no extra column.

**How it works.**
- **Functional (expression) index:** Postgres stores `lower(name)` in the index and enforces uniqueness on that value. Inserting `books` after `Books` produces the same indexed value and fails with a unique violation, which Spring turns into `DataIntegrityViolationException`, which our handler maps to 409.
- **Why the service check stays:** it gives a friendly message in the normal case. The index is the guarantee in the race case. Both are needed.
- **Migration order:** V2 is a new file. V1 is never edited, because Flyway stores its checksum. V2 would fail if existing rows already differ only by case, so the file says to clean data first.
- **Catch-all pitfall:** `@ExceptionHandler(Exception.class)` in a `@RestControllerAdvice` runs before Spring's default resolvers, so it also catches framework exceptions that normally become 404, 405, 415 or 400, and would turn them all into 500. Two things prevent that. Framework exceptions such as `NoResourceFoundException` and `HttpRequestMethodNotSupportedException` implement Spring's `ErrorResponse` interface, so the handler returns their own status. Two that do not implement it, `HttpMessageNotReadableException` and `MethodArgumentTypeMismatchException`, have their own handlers returning 400.
- **No leaking:** the 500 body says "Unexpected error" and never includes the exception message. Messages can contain SQL, class names or data.

**Q: How do you enforce case insensitive uniqueness in Postgres?**
Say: "A unique index on `lower(name)`. The database stores the lowercased value, so names that differ only by case collide. The other options are the `citext` extension or a separate normalised column. I chose the functional index because it needs no extension and no extra column to keep in sync." Example: V2 in this project, with a repository test that inserts `Books` then `books` and expects `DataIntegrityViolationException`.

**Q: You already check for duplicates in the service. Why add the index?**
Say: "The check and the insert are two steps, so two concurrent requests can both pass the check. Only the database can make it atomic. The service check is for a friendly error, the index is for correctness. I handle the resulting exception and return 409 so the client sees the same result either way."

**Q: Why not just edit V1?**
Say: "Flyway records a checksum for every applied migration, so an edited V1 fails at startup on every database that already ran it. Schema history is append only, I fix forward with V2." Follow-up: "What about a database that already has duplicates by case?" Say: "V2 fails, which is the correct behaviour. I would first write a data fix, decide which row wins, then apply the index."

**Q: How do you add a unique index to a large live table without blocking writes?**
Say: "`CREATE UNIQUE INDEX CONCURRENTLY` builds without blocking writes, but it cannot run inside a transaction, and Flyway wraps migrations in one by default, so that migration needs transaction handling turned off. For this small table a normal index is fine." I have not run the concurrent variant in this project.

**Q: What is wrong with a catch-all `@ExceptionHandler(Exception.class)`?**
Say: "It catches everything, including Spring's own exceptions that should be 404, 405, 415 or 400, and silently makes them 500. I either extend `ResponseEntityExceptionHandler`, or check for Spring's `ErrorResponse` and return its status, which is what I did, and I have tests for 400, 404, 405 and 415 to prove it." Example: `CategoryControllerTest` covers malformed JSON, a non numeric id, a wrong method, an unknown path and a wrong content type.

**Q: What should a 500 response contain?**
Say: "A generic message, the status, the path and a way to find the log entry, such as a correlation or trace id. Never the stack trace or exception message, because that exposes internals to attackers. The full detail goes to the log." Known gap: there is no error id yet, the correlation id comes with the gateway.

**Q: Should you log 4xx errors at error level?**
Say: "No. A 404 or 400 is the client's problem and would drown real alerts. Only unexpected 5xx go to `error`. That is why the validation and not found handlers do not log."

**Known gaps.**
- I tested the V1 to V2 path on an empty database through the build. I did not test upgrading a database that already contains rows.
- The 500 handler logs but returns no error id.

## Change 13: Secrets in a `.env` file for compose and Spring

**What and why.** Typing `export POSTGRES_PASSWORD=...` in every terminal is error prone, and a new tab silently loses it. Now there is a git-ignored `.env` holding the values. [.env.example](../.env.example) is the committed template with empty values. `.gitignore` lists `.env`. [application.yml](../product-service/src/main/resources/application.yml) has `spring.config.import: optional:file:../.env[.properties]`. The alternative was committing a `.env` with a default password, which is convenient but puts a credential in git history forever.

**How it works.**
- **Compose:** it reads a file named `.env` in the project folder automatically and uses it to fill `${VAR}` placeholders in `docker-compose.yml`. No `env_file:` line is needed for that. It is substitution in the compose file, not injection into containers, unless you list the variable under `environment:`.
- **Precedence:** a variable exported in your shell beats the same name in `.env`. This is a classic source of "why is it using the old password".
- **`:?` check:** `${POSTGRES_PASSWORD:?message}` fails when the variable is unset or empty, so an empty `POSTGRES_PASSWORD=` line in the template fails fast instead of starting Postgres with no password.
- **Spring:** `spring.config.import` loads another file as a property source. The `[.properties]` suffix tells Spring to parse a file that has no extension. Keys such as `DB_PASSWORD` then resolve in `${DB_PASSWORD}` placeholders.
- **`optional:`:** without it Spring fails at startup if the file is missing. With it, tests and Docker work without the file. In Docker the values arrive as real environment variables from compose.
- **The path** `../.env` is relative to the working directory, which is `product-service/` when started from Gradle. Starting the jar from another folder will not find it.
- **Verified:** a throwaway test pointed the import at a temp file and read the value through a placeholder, and the full build passes with no `.env` present. I have not started the app against your real `.env`, so that is the first thing to check.

**Q: How do you manage secrets across local, CI and production?**
Say: "Locally a git-ignored `.env` with a committed `.env.example` template, so a new developer knows which variables exist but no secret is in the repo. In CI the platform's secret store injects environment variables. In production a secrets manager such as Vault or AWS Secrets Manager, or Kubernetes Secrets, injected at runtime. The application only ever reads environment variables or config, it never knows where they came from, which is the twelve-factor approach."

**Q: Is a `.env` file secure?**
Say: "It is plain text on disk, so it protects against committing secrets, not against someone with access to the machine. Environment variables can also be read through `docker inspect` or the process listing. It is a development convenience. Production needs a secrets manager with access control, rotation and audit." Be honest that Kubernetes Secrets are only base64 unless encryption at rest is enabled.

**Q: A secret was committed by mistake. What now?**
Say: "Treat it as leaked. Rotate it first, because deleting the commit does not help once it was pushed or cloned. Then remove it from history if needed, and add a secret scanner such as gitleaks as a pre-commit hook or CI step so it is caught earlier next time."

**Q: Shell variable and `.env` have different values. Which wins?**
Say: "For compose the shell wins over `.env`. For Spring, real environment variables beat a config import, so the same rule applies. `docker compose config` shows the final resolved values."

**Known gaps.**
- `.env` still holds a plain password on disk.
- The Postgres admin user is used by the app. A per-service role would fix that.
- The `.env` import path depends on the working directory.

## Change 14: product-service Dockerfile and compose entry

**What and why.** product-service now has a [Dockerfile](../product-service/Dockerfile), a [.dockerignore](../product-service/.dockerignore), and a `product-service` entry in [docker-compose.yml](../docker-compose.yml). With these, the app runs as a container next to Postgres on the compose network instead of through `./gradlew bootRun`. Two alternatives were rejected. A single-stage image would ship the JDK, Gradle and the source code. Building the jar on the laptop and only copying it in would make the image depend on whatever happens to be in your local `build/` folder.

**How it works.** The full reasoning for each line is in [docker-deployment-guide.md](docker-deployment-guide.md), Steps 1 to 3. The short version:
- **Multi-stage:** stage 1 (`eclipse-temurin:21-jdk`) builds the jar with the Gradle wrapper. Stage 2 (`eclipse-temurin:21-jre`) copies only the jar, so the final image has no Gradle, no source and no compiler.
- **Layer caching:** `build.gradle`, `settings.gradle` and the wrapper are copied and dependencies are downloaded before `src` is copied. A code change reuses the dependency layer.
- **PID 1 and signals:** the exec form `ENTRYPOINT` makes the JVM PID 1, so `docker stop` sends `SIGTERM` to Java. Spring's `server.shutdown: graceful` and its 20 second phase timeout then drain requests.
- **Networking:** the `docker` profile points the datasource at `postgres:5432`. That is the compose service name, resolved by Docker DNS, and the container port, not the laptop port 5434.
- **Startup order:** `depends_on` with `condition: service_healthy` waits for the Postgres `pg_isready` healthcheck.
- **Credentials:** `DB_USERNAME` and `DB_PASSWORD` are filled from the same `POSTGRES_USER` and `POSTGRES_PASSWORD` variables as the database, from `.env`, so the two can never drift apart. No secret is written in any file.
- **Not verified:** I created the files but did not build the image or start the containers. The first successful `docker compose up` is the proof.

**Interview scenarios and model answers.** See "Interview scenarios and how to answer" in [docker-deployment-guide.md](docker-deployment-guide.md): multi-stage builds, layer caching, `localhost` inside a container, `depends_on` versus healthchecks, non-root, exec form `ENTRYPOINT`, JVM memory, secrets in Docker, and image tags. One extra follow-up worth preparing:

**Q: Your compose file passes the database username as `${POSTGRES_USER:-postgres}` instead of hardcoding it. Why?**
Say: "One source of truth. The database container and the app read the same variable, so changing the user in `.env` changes both. If I hardcoded `postgres` in the app, the database would start with the new user and the app would fail with an authentication error. At larger scale each service would get its own database role and credentials from a secrets manager, not the admin user."

**Known gaps.**
- There is no container healthcheck for product-service itself, so nothing can yet wait for the app to be healthy. Kubernetes probes cover this in Phase 12.
- Port 8082 is published to the laptop. Remove it once the gateway exists.
- The app connects as the Postgres superuser.
- Base images are pinned by tag, not by digest, and they are not scanned.
- The image was not built by me, so the `eclipse-temurin` tags and the `useradd` command are unverified until you build it.

## Change 15: Gradle download in its own Docker layer

**What and why.** In the [Dockerfile](../product-service/Dockerfile), the Gradle download and the library download used to happen in one `RUN ./gradlew dependencies` step, after copying the wrapper and `build.gradle` together. Adding one dependency changed `build.gradle`, which rebuilt that layer from empty and downloaded Gradle itself again, even though its version had not changed. Now the wrapper is copied first and `./gradlew --version` downloads only Gradle in its own layer. Then `build.gradle` is copied and `./gradlew dependencies` downloads only the libraries. The rejected alternative was a BuildKit cache mount (`RUN --mount=type=cache,target=/root/.gradle`). It is faster, because even the library cache survives a rebuild, but the cache lives outside the image and is harder to see and explain. The layer split is plain Docker and easy to show in build output.

**How it works.**
- **No Gradle in the base image:** `eclipse-temurin:21-jdk` has only Java. `gradlew` runs `gradle-wrapper.jar`, which reads `distributionUrl` in [gradle-wrapper.properties](../product-service/gradle/wrapper/gradle-wrapper.properties) (Gradle 9.9.1), downloads and unzips it into `/root/.gradle/wrapper/dists/`, then starts it with your arguments.
- **Layer cache key:** for `COPY` it is a checksum of the copied files, for `RUN` it is the command text plus the layer underneath. If the key matches, Docker reuses the saved layer and prints `CACHED`.
- **The chain rule:** once one layer is rebuilt, every layer after it is rebuilt, starting from the filesystem of the layer before. That is why Gradle had to be downloaded again. The new layer started from a filesystem without `/root/.gradle`.
- **The new order** goes from least to most often changed: wrapper (Gradle version), then `settings.gradle` and `build.gradle` (libraries), then `src` (code).
- **Not verified:** I edited the file but did not build it. Step 7 of [docker-deployment-guide.md](docker-deployment-guide.md) shows how to confirm `--version` stays `CACHED` after a `build.gradle` change.

**Q: How is Gradle installed in your Docker build?**
Say: "It is not installed in the image. The base image only has a JDK. The Gradle wrapper, committed with the project, downloads the exact version pinned in `gradle-wrapper.properties` during the build. So my laptop, CI and Docker all use the same Gradle. I run `./gradlew --version` in its own layer so that download is cached until the wrapper version changes."

**Q: Why not one `COPY . .` and one build command?**
Say: "Then every code change invalidates the first layer, and Docker downloads Gradle and every dependency on every build, which takes minutes. Docker rebuilds everything after the first changed layer. So I copy files in order of how often they change: wrapper, then build files, then source. In this project a Java change reuses both download layers, and a dependency change reuses the Gradle layer." Follow-up: "Can you do better?" Say: "A BuildKit cache mount on `/root/.gradle` keeps the Gradle cache even when the layer is rebuilt, so adding one dependency downloads only that dependency. CI systems can also export the BuildKit cache between runs."

**Q: What if the download fails or is tampered with?**
Say: "The wrapper has a network timeout, and the URL is checked before downloading. To protect against a tampered download I would add `distributionSha256Sum` to `gradle-wrapper.properties`, so the wrapper refuses a zip whose checksum does not match. In a locked-down company network I would point `distributionUrl` at an internal mirror."

**Known gaps.**
- `gradle-wrapper.properties` has no `distributionSha256Sum`, so the downloaded zip is not checked against a known checksum.
- Adding one dependency still downloads all dependencies again. A BuildKit cache mount would fix that.

## Change 16: `chmod +x gradlew` in the Dockerfile

**What and why.** The [Dockerfile](../product-service/Dockerfile) now runs `RUN chmod +x gradlew` right after copying the wrapper. Before, the build relied on `gradlew` already being executable on the machine that ran `docker build`. That is true on your Mac today. But if the repo is cloned on Windows, unpacked from a zip, or the bit is lost in git, `RUN ./gradlew --version` fails with `/bin/sh: ./gradlew: Permission denied`. Two alternatives were rejected:
- `git update-index --chmod=+x gradlew` stores the bit in git. It is worth doing too, but it only protects git checkouts, not zips or copies.
- `COPY --chmod=755 gradlew ./` does the same in one instruction without an extra layer, but it needs BuildKit, and a plain `chmod` is easier to read.

**How it works.**
- **Linux permissions:** each file has read, write and execute bits for its owner, its group and everyone else. To run `./gradlew` directly, the shell needs the execute bit. Without it, the kernel refuses to run the file even though its content is a valid script.
- **`COPY` keeps the mode:** Docker copies the file's permission bits from the build context, the `product-service/` folder on your machine. Whatever is true on the host is true in the image.
- **Windows:** NTFS has no Unix execute bit. Git can store it (mode `100755`), but tools that do not use git, such as zip downloads, lose it.
- **Layer cost:** `chmod` creates a layer holding a second copy of the 8 KB script. That is negligible, and it is in the build stage, which is thrown away, so the final image is unaffected.
- **Not verified:** I edited the file but did not build it.

**Q: Your Docker build fails with `./gradlew: Permission denied`. Why, and how do you fix it?**
Say: "The wrapper script lost its executable bit. `COPY` keeps file permissions from the host, so a checkout from Windows or a zip can produce a non-executable `gradlew`. I fix it in two places. In the Dockerfile, `RUN chmod +x gradlew` makes the build independent of the host. In git, `git update-index --chmod=+x gradlew` stores the bit so every checkout gets it. A quick workaround is `sh ./gradlew`, because then the shell reads the file instead of executing it."

**Q: Does an extra `RUN` line make the image bigger?**
Say: "Every `RUN` adds a layer, and a `chmod` copies the changed file into that new layer. Here it happens in the build stage, which is discarded. Only what I copy into the runtime stage ends up in the final image. In a single-stage image I would merge it with the next command, or use `COPY --chmod`."

**Known gaps.**
- `product-service/` is not committed yet, so git does not hold the executable bit for `gradlew`. After committing, run `git ls-files -s product-service/gradlew` and look for mode `100755`.

## Change 17: Request logging through `DispatcherServlet` debug level

**What and why.** product-service logged nothing for a normal request. The only log statement was the 500 handler in `GlobalExceptionHandler`, so `docker compose logs -f product-service` stayed silent while you called the API. [application.yml](../product-service/src/main/resources/application.yml) now sets `org.springframework.web.servlet.DispatcherServlet: debug`. It is in the base file, and the `docker` profile does not override it, so it applies both locally and in Docker. Three alternatives were rejected:
- `org.springframework.web: debug` (the whole package) also logs mapping details and a preview of every request and response body. That is noisy, and in user-service later it would print emails and passwords from login requests.
- A custom servlet filter could log method, path, status and duration as one `info` line. It is cleaner, but it is code to write and test for something configuration already does.
- Setting it only through a compose environment variable would make it Docker-only and easy to forget.

**How it works.**
- **Front controller:** every Spring MVC request goes through one servlet, `DispatcherServlet`. It finds the controller method, calls it, and writes the response. Because every request passes through it, its logger sees all of them.
- **Log levels:** Logback, Spring Boot's default logging library, prints a message only if its level is at or above the level configured for that logger. `DispatcherServlet` writes its per-request lines at `debug`, so they are hidden at the default `info` level. Setting this one class to `debug` shows them.
- **Logger names follow class names,** and levels are inherited down the package tree. Configuring the full class name affects only that class, not its siblings in `org.springframework.web`.
- **Expected output** (not verified, I did not run it): `GET "/categories", parameters={}` when a request arrives and `Completed 200 OK` when it finishes. Spring masks request parameters and headers by default, which is why it may print `parameters={masked}`.
- **Rebuild needed:** the file is packed into the jar, so Docker needs `docker compose up -d --build product-service`. A compose variable `LOGGING_LEVEL_ORG_SPRINGFRAMEWORK_WEB_SERVLET_DISPATCHERSERVLET` would override it without a rebuild.

**Q: How do you see which requests hit your service?**
Say: "Every Spring MVC request goes through `DispatcherServlet`, which logs the method, path and final status at debug level. I enabled debug for that one class in the base `application.yml`, not for the whole `org.springframework.web` package, because the package level also logs request and response bodies. At larger scale I'd use proper access logs or a filter that writes one structured line per request with the correlation ID and duration, and I'd rely on tracing in Zipkin and metrics in Prometheus rather than reading logs."

**Q: Why not just set the root logger to debug?**
Say: "It turns on debug for every library at once: Hibernate, Hikari, Tomcat, Spring internals. You get thousands of lines, real data in the logs, and slower requests. Logger levels are hierarchical by package, so I raise exactly the logger I need."

**Q: Can you change a log level without restarting?**
Say: "Yes, with the actuator `loggers` endpoint: a `POST` to `/actuator/loggers/<name>` changes the level at runtime. This service exposes only `health` and `info`, because the `loggers` endpoint must be protected or anyone could flood the logs. Without it, an environment variable plus a container restart avoids a rebuild."

**Known gaps.**
- It logs at `debug`, so it disappears if someone raises that logger's level, and it has no duration and no correlation ID. A request-logging filter would add both, once the correlation ID exists in the gateway phase.
- Logs are plain text, not the structured JSON that CLAUDE.md asks for.
- It applies in every environment, including a future production setup. There the level should come from config, not the base file.

## Change 18: Product entity and its many-to-one relationship with Category

**What and why.** A product belongs to exactly one category. [Product](../product-service/src/main/java/com/learn/product/entity/Product.java) has `@ManyToOne(fetch = LAZY, optional = false)` with `@JoinColumn(name = "category_id")`, and [V3](../product-service/src/main/resources/db/migration/V3__create_product_table.sql) adds the foreign key, two `CHECK` constraints (price above 0, stock not negative) and an index on `category_id`. Only the "many" side is mapped. Two alternatives were rejected:
- **Bidirectional now** (`@OneToMany(mappedBy = "category") List<Product> products` on Category). No endpoint needs `category.getProducts()`. A collection must be kept in sync on both sides, can load thousands of rows by accident, and causes `toString` and `equals` loops. It arrives with the N+1 experiment, where it has a real use.
- **A plain `categoryId` number**, like `Review.userId`. Category and Product live in the same database, so a real relationship plus a foreign key gives integrity for free.

`CategoryService.delete` now refuses to delete a category that still has products and returns 409 `Category 3 still has products`.

**How it works.**
- **Owning side:** the side whose table holds the foreign key. Hibernate writes `category_id` from `Product.category`. A `mappedBy` collection is the inverse side, a read-only mirror. Changing only the inverse side changes nothing in the database.
- **LAZY:** Hibernate puts a proxy (a runtime subclass of Category) in the field. The first call to a getter other than `getId()` runs a `SELECT`. `getId()` does not, because the proxy already knows the id. `@ManyToOne` and `@OneToOne` are EAGER by default in the JPA spec, collections are LAZY, so the annotation must say `LAZY` explicitly.
- **Entity graph:** the response shows `categoryName`. `@EntityGraph(attributePaths = "category")` on `findWithCategoryById` and on the inherited `findAll(Specification, Pageable)` makes Hibernate join the category into the same `SELECT`. Spring Data does not add the graph to the page's count query.
- **`findById` versus `getReferenceById`** for the category in create and update: `findById` runs a `SELECT` and gives a clean 404 for an unknown id. `getReferenceById` returns a proxy without any query, so a wrong id only fails at `INSERT` with a foreign key violation, which our handler would turn into a misleading 409.
- **Index on the foreign key:** Postgres does not create one automatically (MySQL's InnoDB does). Without it, the category filter scans the whole table, and every delete of a category row scans `product` to check the constraint.
- **Delete guard:** the service check gives a readable 409. The foreign key is the real guarantee if a product is added at the same moment.
- **Not verified by running:** I expect a page of products to cost two queries (the joined select and the count) from how entity graphs work. Check it in the SQL log, which the default profile prints.

**Q: What is the owning side of a relationship, and what does `mappedBy` do?**
Say: "The owning side is the entity whose table has the foreign key, and Hibernate only looks at that side when it writes the column. `mappedBy` on the other side says 'this collection is a mirror of that field', so it is not written. The trap is updating only the inverse collection and wondering why nothing is saved. In my product-service, `Product.category` owns `category_id`, and I mapped only that side because no use case needs a category's product list yet. In a larger model I would still default to unidirectional `@ManyToOne` and add collections only where a query needs them."

**Q: Why LAZY on a many-to-one?**
Say: "Because the default is EAGER, which loads the category every time any product is loaded, even when nobody needs it, and with lists that becomes extra queries. LAZY puts a proxy in the field and loads on first access. The cost is `LazyInitializationException` if you touch it after the transaction ended, which I avoid by building the response inside the service. When I do need the category, I ask for it explicitly with an entity graph, so the decision is per use case."
Follow-up: **"How many queries does one page of 20 products run?"** Say: "Two: the select with a join to category, and the count for `totalElements`. Without the entity graph it would be the select, the count, and up to 20 more for the categories. Hibernate's persistence context removes duplicates, so it is one per distinct category. That is the N+1 problem." Follow-up: **"Why not `JOIN FETCH`?"** Say: "Equally valid. An entity graph can decorate an inherited method like `findAll(Specification, Pageable)` without writing the query. I would avoid fetching a collection together with pagination, because Hibernate then paginates in memory. A many-to-one is safe."

**Q: `findById` or `getReferenceById` when you only need the foreign key?**
Say: "`getReferenceById` saves a query by returning a proxy, which is great for bulk inserts when I know the id exists. For user input I use `findById`, because an unknown id should be a clear 404, not a constraint violation at insert time."

**Known gaps.**
- No `@OneToMany` on Category yet. It comes with the N+1 experiment.
- An unknown `categoryId` in the request body returns 404. Some teams prefer 400 or 422, because the URL itself exists. I chose consistency with the other not found errors.
- The two-query count is reasoned, not measured.

## Change 19: Product CRUD, PUT versus PATCH

**What and why.** [ProductController](../product-service/src/main/java/com/learn/product/controller/ProductController.java) has `POST`, `GET` (list and search), `GET /{id}`, `PUT`, `PATCH` and `DELETE`. `PUT` takes the full [ProductRequest](../product-service/src/main/java/com/learn/product/dto/ProductRequest.java), the same DTO as `POST`, and replaces every field. `PATCH` takes [ProductPatchRequest](../product-service/src/main/java/com/learn/product/dto/ProductPatchRequest.java) with only `price` and `stock`, where a missing field means "unchanged". The rejected alternative was JSON Merge Patch (RFC 7386) or JSON Patch (RFC 6902) handled generically. They are more flexible, but need a `JsonNode` and reflection-style merging. A small DTO is obvious to read and enough for two fields.

**How it works.**
- **Create:** the service loads the Category and calls the `Product` constructor. MapStruct only maps entity to response here, because creation needs a loaded Category, and a two-source mapper would need explicit mappings since both objects have `name` and `description`.
- **`save` on a new entity** calls `persist`. With `IDENTITY` the `INSERT` runs immediately to get the id, and Hibernate sets `version` to 0.
- **PUT:** load, call `product.update(...)`, and let dirty checking write the `UPDATE`. `flushAndMap` flushes before mapping, so the response already shows the incremented `version` and the new `updatedAt`.
- **PATCH:** only non-null fields are applied. If nothing actually changed (an empty body, or the same values), dirty checking finds no difference, no `UPDATE` runs, and the version stays the same. That is a nice thing to show in the SQL log.
- **Validation:** `@Valid` on every `POST`, `PUT` and `PATCH` body. Price rules live in one composed constraint, `@ValidPrice` (see Change 20). The database `CHECK` constraints back them up.
- **Verified:** the controller and service tests for these paths pass (I ran them). The full-stack test `productLifecycleEndsWithSoftDelete` (create, PATCH stock, version 0 to 1, search, delete, 404, category 409) is written but needs Docker, so it is not run yet.

**Q: PUT versus PATCH, and which is idempotent?**
Say: "PUT sends the whole resource and replaces it, PATCH sends only the changes. PUT is idempotent by definition: sending it twice leaves the same state. PATCH is idempotent only if its operations set values. My PATCH sets absolute price and stock, so it is idempotent, but something like `{\"stockDelta\": -1}` would not be, and would need an idempotency key like `POST /orders`." Example: `PATCH /products/1` with `{\"stock\":3}` changes stock and leaves name, price and category untouched.

**Q: With records, how do you tell "set this to null" from "not sent"?**
Say: "You cannot, both arrive as null. That is fine here because price and stock are never null. If a field can be cleared, I would use JSON Merge Patch on a `JsonNode`, or a wrapper like `JsonNullable` that has three states. At larger scale I would document PATCH semantics explicitly in the OpenAPI spec."

**Q: What does an empty PATCH body do?**
Say: "It returns 200 with the unchanged product, and no SQL `UPDATE` runs, because dirty checking sees no change. Some APIs reject it with 400. I accepted it as a harmless no-op. A class-level constraint like my `@ValidPriceRange` would make it a 400 if the team prefers that."

**Known gaps.**
- PATCH cannot clear a field, and an empty PATCH is accepted.
- Two users editing the same product can still overwrite each other across requests. See Change 22.

## Change 20: Product search three ways, and a custom validator

**What and why.** CLAUDE.md asks for search by name, category and price range "using derived queries, then `@Query` (JPQL), then Specification". All three are in [ProductRepository](../product-service/src/main/java/com/learn/product/repository/ProductRepository.java). `GET /products` uses the Specification from [ProductSpecifications](../product-service/src/main/java/com/learn/product/repository/ProductSpecifications.java). The other two are kept only so `ProductRepositoryTest.allThreeSearchStylesFindTheSameProducts` can compare them. Rejected: three endpoints or a "search mode" parameter, which would confuse the API. Rejected: Querydsl, which needs another code generator, while Specification is built into Spring Data JPA.

The query parameters bind to [ProductSearchCriteria](../product-service/src/main/java/com/learn/product/dto/ProductSearchCriteria.java), which has a custom class-level constraint [@ValidPriceRange](../product-service/src/main/java/com/learn/product/dto/ValidPriceRange.java). `minPrice=500&maxPrice=10` returns 400 `minPrice must not be greater than maxPrice` and the service is never called. Rejected: checking it in the service, because invalid input should stop at the edge, and the constraint is reusable and testable on its own.

**How it works.**
- **Derived query:** Spring Data parses the method name at startup. `NameContainingIgnoreCase` becomes `upper(name) like upper(?)` with `%` around the value, `CategoryId` becomes `category.id = ?`, `PriceBetween` becomes `price between ? and ?`. A typo in a property name fails the application start, not the first request.
- **JPQL:** written against entities and fields (`p.category.id`), not tables, and Hibernate parses it at startup too. For a `Page` result, Spring Data derives the count query.
- **The limit of both:** every parameter is required. Optional filters in JPQL need `(:name IS NULL OR ...)` for each filter, which gets unreadable. On Postgres that pattern is also known to fail with "could not determine data type of parameter" when null is bound. I did not try it in this project.
- **Specification:** a lambda `(root, query, builder) -> Predicate` using the Criteria API. The service adds only the filters the client sent to a list and calls `Specification.allOf(list)`. With an empty list it becomes `Specification.unrestricted()`, so there is no `WHERE` clause. I confirmed that in the Spring Data JPA 4.1.2 bytecode. Spring Data JPA 4 replaced the old `Specification.where(null)` style with `unrestricted()`, so 3.x tutorials are out of date here.
- **Injection:** the search text is a bound parameter, never concatenated into SQL, in all three styles.
- **Binding:** `@Valid @ModelAttribute` builds the record through its constructor from the query string. `minPrice=cheap` becomes a field error marked as a binding failure. The handler turns it into `minPrice has an invalid value` instead of Java's conversion message, which names classes. A class-level error has no field, so the handler reads `getAllErrors()`, not only field errors.
- **Custom constraint:** the annotation names its validator with `@Constraint(validatedBy = PriceRangeValidator.class)`. The validator implements `ConstraintValidator<ValidPriceRange, ProductSearchCriteria>`. By convention it returns true for missing bounds, so other constraints handle nulls. `@ValidPrice` is a composed constraint: it has no validator of its own, it bundles `@DecimalMin("0.01")` and `@Digits(integer = 10, fraction = 2)`, which match the `NUMERIC(12, 2)` column.
- **Verified:** the controller tests for min above max, a non-numeric price, and the captured criteria pass (I ran them). The repository comparison test is written but needs Docker.

**Q: Derived query, `@Query` or Specification: when do you use each?**
Say: "Derived queries for simple, fixed lookups like `findByProductId`. They are checked at startup and need no SQL. `@Query` when the name would get too long, or I need joins, projections or functions. Specification when filters are optional and combined at runtime, because I only add the predicates the client sent. In my product search all three return the same result in a test, but only the Specification handles 'filter by name only' without writing every combination. At larger scale I would move free-text search to Postgres full-text search, or to Elasticsearch fed by events."

**Q: How do you validate a rule that involves two fields?**
Say: "A class-level custom constraint. A field annotation only sees its own field, so I put `@ValidPriceRange` on the criteria record and a `ConstraintValidator` compares min and max. The error then has no field name, so my handler reports class-level errors by their message. It runs before the controller method, so the service never sees invalid input." Follow-up: **"Can a validator use a Spring bean?"** Say: "Yes, Spring creates validators through its bean factory, so constructor injection works. I would avoid database calls in validators though. That hides queries in validation."

**Q: Is `LIKE '%phone%'` fast?**
Say: "No. A normal B-tree index cannot help with a leading wildcard, so Postgres scans the table. For this size it does not matter. For real data I would add a trigram GIN index (`pg_trgm`), or use full-text search, and confirm with `EXPLAIN ANALYZE`, which is JPA topic 13 in this project."

**Known gaps.**
- Attribute names in Specifications are string constants. The JPA static metamodel (`Product_.name`, generated by `hibernate-processor`) would make them compile-time safe.
- `%` and `_` typed by a user act as wildcards. They should be escaped.
- The derived and JPQL methods exist only for learning.

## Change 21: Soft delete with `@SQLRestriction`

**What and why.** `DELETE /products/{id}` sets `deleted = true` instead of removing the row. Reviews, and later orders, point to products, and history should survive. Rejected alternatives:
- **Hard delete:** breaks foreign keys from reviews and loses history.
- **Hibernate's `@SoftDelete`** (6.4 and later): less code, but it hides the mechanism, and CLAUDE.md asks for a visible `deleted` flag with `@SQLRestriction`.
- **`@SQLDelete`** overriding `repository.delete()`: the custom SQL must also check the `@Version` column, which is easy to get wrong. An explicit `markDeleted()` is obvious.

**How it works.**
- `ProductService.delete` loads the product and calls `markDeleted()`. Dirty checking turns it into `UPDATE product SET deleted = true, version = version + 1, updated_at = ... WHERE id = ? AND version = ?`. So the soft delete is audited and protected by optimistic locking.
- `@SQLRestriction("deleted = false")` (Hibernate 6.3 and later, replacing the deprecated `@Where`) is a SQL fragment that Hibernate appends whenever it selects Product: derived queries, JPQL, Criteria, and lookup by id. `GET /products/{id}` of a deleted product is therefore 404, and `existsById` in `ReviewService` treats it as missing.
- **Native SQL is not changed.** `existsByCategoryIdIncludingDeleted` uses that on purpose, because deleted rows still hold the foreign key and still block deleting their category.
- **Persistence context trap:** inside one transaction, `findById` can return the cached entity without running SQL, so the filter never applies. `ProductRepositoryTest.softDeletedProductIsHiddenFromQueries` flushes and clears first. It is written but not run by me.
- Reviews are hard deleted for contrast: nothing points to them, and there is no history requirement.

**Q: How do you implement soft delete with JPA?**
Say: "A `deleted` flag and `@SQLRestriction` on the entity, so Hibernate adds `deleted = false` to every query and lookup for it. Delete becomes an update that sets the flag. The benefit is history and safe foreign keys. The cost is that every reader must respect the flag, and native SQL or reporting tools do not get it automatically. In product-service, `DELETE /products/1` returns 204, the row stays, and `GET /products/1` returns 404."
Follow-up: **"What are the downsides?"** Say: "Unique constraints: a deleted row still blocks a new one with the same value, which I would fix with a partial unique index `WHERE deleted = false`. Foreign keys still point at deleted rows, which is why my category delete returns 409 even when the list looks empty. Tables keep growing, so an archive job is needed. And privacy law can require real deletion, so personal data needs a hard delete or anonymization path."

**Q: How would you restore a product?**
Say: "`@SQLRestriction` hides it from every JPA query, so I would flip the flag with a native update, or map a second read-only entity on the same table without the restriction for admin screens. I have not built this."

**Known gaps.**
- No restore endpoint, no partial index, no archive job.
- A category whose products are all soft deleted still cannot be deleted, and the 409 message can confuse a client that sees no products.
- Reviews of a deleted product can still be updated or deleted through `/reviews/{id}`.

## Change 22: Optimistic locking with `@Version` on Product

**What and why.** `Product.version` (`BIGINT NOT NULL` in V3) is annotated with `@Version` and returned in the response. Any `OptimisticLockingFailureException` becomes 409 with a fixed message. This prepares CLAUDE.md pattern 5, stock reservation with retry, where Kafka consumers will update the same stock concurrently. Rejected: pessimistic locking (`@Lock(PESSIMISTIC_WRITE)`, which is `SELECT ... FOR UPDATE`). It blocks other writers for the whole transaction and risks deadlocks. It is the better choice only when conflicts are frequent and transactions very short.

**How it works.**
- Hibernate sets `version = 0` on insert. Every update becomes `UPDATE product SET ..., version = 1 WHERE id = ? AND version = 0`. If zero rows match, someone else changed the row first. Hibernate throws `StaleObjectStateException` (JPA: `OptimisticLockException`), Spring translates it to `ObjectOptimisticLockingFailureException`, and the handler returns 409.
- Merging a detached copy with an old version fails during `merge`, before any SQL runs. That is what `ProductRepositoryTest.staleCopyCannotOverwriteANewerVersion` simulates (written, not run by me). The controller test for the 409 mapping passes (I ran it).
- `flushAndMap` flushes inside the request, so a conflict surfaces as this request's 409 and not at commit after the response was built.
- For a wrapper-type version (`Long`), Spring Data's `save` treats `version == null` as "new" (`persist`) and anything else as existing (`merge`).
- **Why no automatic retry for PUT or PATCH:** retrying a user's edit would overwrite the other person's change, which defeats the lock. Retry fits server-side operations like "reserve 1 unit", which re-read and recompute.

**Q: Optimistic versus pessimistic locking?**
Say: "Optimistic assumes conflicts are rare. It holds no lock, and detects a conflict at write time through a version column, so the loser gets an error and retries. Pessimistic takes a row lock with `SELECT FOR UPDATE`, so others wait. Optimistic scales better and cannot deadlock, but a hot row with many conflicts causes many retries. In product-service I use `@Version` on products and return 409 on conflict. For a flash sale on one product I would consider pessimistic locking, or an atomic `UPDATE ... SET stock = stock - 1 WHERE stock >= 1`."

**Q: Two admins open the edit page and both save. What happens in your code?**
Say honestly: "Each PUT loads the latest row and applies its full body, so the second save silently wins. That is a lost update. `@Version` only protects the short window inside one request. The fix is to make the client send the version it read: GET returns `ETag: \"3\"`, PUT sends `If-Match: \"3\"`, and a mismatch returns 412 Precondition Failed. Or the version goes in the body. I left it out to keep the CRUD simple, and it is the first thing I would add." Naming this gap yourself is stronger than being caught by it.

**Q: When do you retry on an optimistic lock failure?**
Say: "For server-side read-modify-write such as reserving stock: catch the conflict, re-read, re-apply, with a small limit and backoff. Each attempt needs a new transaction, so the retry must sit outside the `@Transactional` method. A retry inside the same class hits the self-invocation pitfall. Spring Retry or Resilience4j can do it declaratively."
Follow-up: **"Do bulk JPQL updates respect `@Version`?"** Say: "No. `@Modifying @Query(\"update ...\")` bypasses the entity, so you must increment and check the version in the query yourself."

**Known gaps.**
- No client-supplied version, so lost updates across requests are possible.
- No retry yet. It comes with the stock reservation methods.

## Change 23: Review CRUD, nested URLs, a cross-service id, hard delete

**What and why.** [ReviewController](../product-service/src/main/java/com/learn/product/controller/ReviewController.java) has `POST` and `GET` on `/products/{productId}/reviews`, and `PUT` and `DELETE` on `/reviews/{id}`. A review is many-to-one with Product. The reviewer is a plain `userId` taken from the `X-User-Id` header, with no foreign key, because users live in `users_db` (database per service). Rejected alternatives:
- **Nesting update and delete** under the product (`/products/{p}/reviews/{r}`): the review id is enough, and nesting would force a check that the review really belongs to that product.
- **`userId` in the request body:** any client could post as someone else.

**How it works.**
- Create loads the product with `findById`, so an unknown or soft-deleted product gives 404.
- List first calls `existsById` (a JPQL count, so `@SQLRestriction` applies). An unknown product is 404, not an empty page. Then the derived `findByProductId` filters on `review.product_id` directly. Newest first through `@PageableDefault(sort = "createdAt", direction = DESC)`.
- `ReviewMapper` reads `product.id` from the lazy proxy without loading the product.
- A missing header raises `MissingRequestHeaderException`, which Spring marks as 400, so the catch-all keeps 400. A non-numeric header is a type mismatch, also 400. Both are tested.
- Delete is `repository.delete(entity)`, which is `em.remove`, and a SQL `DELETE` at flush.
- `CHECK (rating BETWEEN 1 AND 5)` backs up `@Min(1) @Max(5)`. `ReviewRepositoryTest` proves the database rejects 6 (written, not run by me).

**Q: How do you reference data that lives in another service's database?**
Say: "By id only, without a foreign key, because the database cannot see the other database. Integrity then comes from the design. Here the user id comes from a JWT the gateway validated, so the user existed at that moment. If I need to check, I can call the other service, which adds runtime coupling, or keep a local copy of user ids fed by events. In my reviews, `user_id` is a plain column with a comment explaining why there is no constraint."

**Q: Can a user edit someone else's review?**
Say: "Today yes, that is a known gap. CLAUDE.md puts ownership practice on Address. The fix is the same pattern: `findByIdAndUserId`, a 404 for others, and an admin bypass based on `X-User-Roles`."

**Q: Your 201 `Location` points to `/reviews/3`, but there is no `GET /reviews/{id}`.**
Say: "Correct. `Location` identifies the created resource, and that URI does accept PUT and DELETE. CLAUDE.md lists no GET there, so I did not add one. If clients need it, it is a five-line endpoint."

**Known gaps.**
- No ownership check on review update and delete.
- One user can review the same product many times. A unique index on `(product_id, user_id)` plus a 409 would fix it.
- `userId` is not checked against user-service. There is no average rating.

## Change 24: user-service and Address CRUD with ownership checks

**What and why.** A new Spring Boot project, [user-service](../user-service/) (port 8081, `users_db`), has the same build, package layout, error format and test setup as product-service. Code such as `AuditableEntity`, `PageResponse` and `GlobalExceptionHandler` is copied, because CLAUDE.md forbids shared code. Migrations: [V1 users](../user-service/src/main/resources/db/migration/V1__create_users_table.sql), [V2 address](../user-service/src/main/resources/db/migration/V2__create_address_table.sql). `Address` is many-to-one with `User`. The endpoints live under `/users/me/addresses`, and the caller always comes from `X-User-Id`. Register, login and JWT are not part of this change. Until they exist, tests save users through the repository and the README shows a manual insert. Rejected alternatives:
- **`/users/{userId}/addresses`:** every endpoint must compare the path id with the caller, and one forgotten check is an IDOR hole. With `me` there is no id to tamper with.
- **Load, then compare in Java** (`address.getUser().getId().equals(userId)`): works, but putting the owner in the query (`findByIdAndUserId`) cannot be forgotten and never loads another user's row.
- **403 for someone else's address:** that confirms the id exists, which lets an attacker enumerate ids. 404 is the usual recommendation (OWASP).

**How it works.**
- `findByIdAndUserId(id, userId)` is a derived query: `where a.id = ? and a.user_id = ?`. A wrong owner and a missing id give exactly the same result. `findByUserId` does the same for the list.
- Create loads the user with `findById`, so an unknown `X-User-Id` gives 404 `User not found with id 7`.
- The table is `users` because `user` is a reserved word in Postgres. `role` is stored with `@Enumerated(EnumType.STRING)`, plus a `CHECK` constraint. A unique index on `lower(email)` is ready for registration.
- **Trust model:** the service trusts `X-User-Id` only because the gateway will be the only thing that can reach it (Docker internal network). The gateway must strip any client-sent `X-User-Id` and set it from the validated JWT. Today port 8081 is published to localhost for curl, so anyone on the laptop can send any id.
- **Docker:** a Dockerfile, a `.dockerignore` and a compose entry exist, copies of product-service's apart from port and database. They are written, not built.
- **Verified:** both services compile without warnings, and the user-service controller and service tests pass (I ran them). `AddressRepositoryTest` and the full-stack `UserServiceApplicationTests` (owner reads and updates, a stranger gets 404 on read and delete, list isolation) need Docker and are not run yet.

**Q: How do you stop a user reading another user's data by changing the id in the URL?**
Say: "That is IDOR, insecure direct object reference. I never trust ids for ownership. The owner comes from the authenticated identity, here the `X-User-Id` the gateway derives from the JWT, and it is part of the query, `findByIdAndUserId`. Someone else's address simply does not exist for you. The URL is `/users/me/addresses`, so there is no user id to change. At larger scale I would add authorization tests for every endpoint, and possibly row-level security in Postgres as a second layer."
Follow-up: **"403 or 404?"** Say: "404 for resources the caller should not know exist, because 403 confirms the id is real. 403 when the caller knows the resource but lacks a permission, like a USER calling an admin endpoint."
Follow-up: **"Why trust a header?"** Say: "Only because of the network design: the gateway validates the token and is the only route in. That is perimeter trust. A zero-trust setup would pass the JWT on and have each service verify it, or use mTLS between services."

**Q: An admin must see any user's addresses. How?**
Say: "A separate endpoint such as `/admin/users/{id}/addresses` that checks the ADMIN role from `X-User-Roles`. I keep `/me` strictly self-service, so a bug in the admin path cannot weaken the user path."

**Q: Why copy code between services instead of a shared library?**
Say: "A shared library couples releases. A change to it forces every service to upgrade and redeploy, and teams lose independence. Copying a few small classes is cheaper than that coupling. Where sharing pays off, such as observability setup, I would use a versioned platform library or a Spring Boot starter that services upgrade on their own schedule."

**Known gaps.**
- No registration yet, so users are inserted by hand.
- The header is not verified against anything until the gateway exists.
- No limit on addresses per user, and no "default address" flag.
- Address fields are flat. An `@Embeddable` value object is a later JPA topic.
- No user delete. If one were added, it would fail on the address foreign key, which has no `ON DELETE CASCADE`.

## Change 25: Error handling for sort fields, class-level errors and conflicts

**What and why.** Four small fixes in both [GlobalExceptionHandler](../product-service/src/main/java/com/learn/product/exception/GlobalExceptionHandler.java) classes:
1. `GET /categories?sort=colour` used to return 500. `PropertyReferenceException` now returns 400 `Unknown sort property colour`.
2. Validation messages now include class-level errors (`@ValidPriceRange`), and type conversion errors get a safe message.
3. `DuplicateResourceException` and the new `ResourceInUseException` share one 409 handler. `OptimisticLockingFailureException` gets its own 409 with a fixed message, because its own message contains class names.
4. Header names moved to a `RequestHeaders` constants class, since `X-User-Id` is now used in three places.

**How it works.**
- Spring Data resolves `sort=colour` against the entity when it builds the query. The resulting `PropertyReferenceException` is not a Spring web `ErrorResponse`, so the catch-all treated it as unexpected.
- In Spring Data 4 the class moved to `org.springframework.data.core` (it was `org.springframework.data.mapping`). It extends `NestedRuntimeException`, not `IllegalArgumentException`, so the repository's exception translation passes it through unchanged. I checked both in the 4.1.2 jar.
- **Verified:** the controller test with a thrown `PropertyReferenceException` passes (I ran it). The full-stack test `unknownSortPropertyReturns400` proves the real path, but needs Docker and is not run yet.

**Q: Why could an invalid `sort` parameter be a 500?**
Say: "Spring Data checks the sort property only when it builds the query, and the exception is not a web error type, so a catch-all treats it as a server failure. It is a client mistake, so it should be a 400. I map `PropertyReferenceException` explicitly." Follow-up: **"Should clients be able to sort by any field?"** Say: "No, at scale I would whitelist sort fields. Sorting a big table by an unindexed column is expensive, which makes it an easy denial of service. Today any entity property is accepted."

**Known gaps.**
- Sort fields are not whitelisted.

## Known gaps summary (say these before they are asked)

| Gap | Fix |
|---|---|
| `createdBy`, the review author and address ownership all trust `X-User-Id` | Safe only behind the gateway on an internal network. The gateway must strip and set it from the JWT |
| `correlationId` is `null` | The gateway adds it in the gateway phase |
| Postgres runs as superuser | Per-service role with minimal rights |
| `IDENTITY` ids disable insert batching | Use `SEQUENCE` if bulk inserts appear |
| Repository and full-stack tests for Product, Review and Address were written but not run by me (they need Docker) | Run `./gradlew clean build` in both services |
| Lost update across two HTTP requests (no `If-Match`) | ETag from `version`, `If-Match` on PUT and PATCH, 412 on mismatch |
| Reviews have no ownership check | `findByIdAndUserId`, as Address does |
| No `POST /auth/register`, users are inserted by hand | Comes with the authentication step |
| Sort fields are not whitelisted | Allow-list per endpoint |
| 500 errors have no error id for support | Return a generated id in the body and log it, or use the trace id once tracing exists |
