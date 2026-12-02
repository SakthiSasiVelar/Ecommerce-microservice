# CLAUDE.md

## Project goal

Learning project: a small e-commerce system built as microservices to practice Spring Boot, Kafka and distributed system concepts that are common in interviews and production.

This is NOT a full e-commerce app. Implement only what is needed to demonstrate each concept. Do not build full CRUD for every entity.

## Top priority: clean, easy to revise code

This rule outranks everything else in this file except the security rules. Every piece of code must be easy to read and easy to revise later, because the author will come back to it for interview prep.

- Small classes and small methods, each doing one thing (single responsibility)
- Clear, descriptive names for classes, methods and variables. No abbreviations, no cryptic names
- Keep layers separate: controllers only handle HTTP, services hold business logic, repositories only talk to the database
- No duplicated code. Extract a method or class when the same logic appears twice
- No magic numbers or strings. Use constants, enums or config properties
- Methods stay short (aim for under 20 lines) with few parameters. Avoid deep nesting, prefer early returns
- Consistent formatting and the same package layout in every service
- Comments explain why, not what. Remove dead code and unused imports
- Prefer simple, obvious solutions over clever ones
- One concept per commit and per file, so changes are easy to review and revert

## After every change: explain it and prepare the interview answer

Every change (feature, fix, refactor, config, infra) ends with a detailed explanation and interview preparation. The goal is that the author can explain the change confidently and convince an interviewer.

Write it in `docs/interview-guide.md`, under a heading for the change. Keep the chat reply to a short summary that points to that section.

Each entry must contain:

1. **What and why**: what changed, the problem it solves, and the alternative that was rejected
2. **How it works**: the mechanism underneath (what Spring, Hibernate, Postgres, Kafka or Docker does), not only the annotation
3. **Interview scenarios**: the likely questions, including the follow-up questions an interviewer uses to test depth
4. **Model answers**, written the way they would be spoken, in this order: direct answer, mechanism, trade-off, a concrete example from this project, and what you would do differently at larger scale
5. **Known gaps**: honest limits of the current code and how to fix them. Naming a weakness before the interviewer finds it builds trust

Rules for the write-up:

- Plain language first, then the technical term
- Real examples from this codebase, not generic textbook text
- Never invent behaviour. If something was not verified, say so
- No em dashes

## Tech stack

- Java 21, Gradle (Groovy DSL, `build.gradle` per service, wrapper `./gradlew`), no multi-project root build. Each service builds on its own
- Spring Boot 4.1.2 with these plugins in every service:

```gradle
plugins {
    id 'java'
    id 'org.springframework.boot' version '4.1.2'
    id 'io.spring.dependency-management' version '1.1.7'
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}
```

- Spring Web, Spring Data JPA, Spring Security, Spring Kafka, Spring Cloud Gateway
- Spring Boot 4 is newer than much of the common documentation. Before adding any dependency, check the Spring Boot 4.1 docs and release notes for the correct starter names, package names and breaking changes. Do not assume Spring Boot 3 conventions still apply
- Spring Cloud (gateway) and Resilience4j versions must be compatible with Spring Boot 4.1.2. Look up the matching Spring Cloud release train before adding them, and pin it with the BOM in `dependencyManagement`
- PostgreSQL (one container, one database per service), Flyway migrations
- Redis (cache, rate limiting)
- Kafka in KRaft mode (no Zookeeper) plus Kafka UI
- Resilience4j, Micrometer, OpenTelemetry, Zipkin, Prometheus, Grafana
- Testing: JUnit 5, Mockito, Testcontainers
- Everything runs in Docker via docker-compose

## Repository layout

Each service is an independent Spring Boot project in its own folder with its own `build.gradle`, `settings.gradle`, Gradle wrapper and Dockerfile.

```
ecommerce/
├── api-gateway/
├── user-service/
├── product-service/
├── order-service/
├── payment-service/
├── notification-service/
├── infra/                 (prometheus.yml, grafana provisioning, init SQL)
├── docker-compose.yml
├── CLAUDE.md
└── README.md
```

Services must never share code, entities or database tables. Shared event contracts are duplicated per service (or documented in `docs/events.md`).

## Services and responsibilities

| Service | Port | DB | Purpose |
|---|---|---|---|
| api-gateway | 8080 | none | Routing, JWT validation, rate limiting, correlation ID |
| user-service | 8081 | users_db | Register, login, issue JWT (access and refresh) |
| product-service | 8082 | products_db | Product list/get/search, stock reserve and release, Redis cache |
| order-service | 8083 | orders_db | Create order, get order status, saga, outbox |
| payment-service | 8084 | payments_db | Fake payment (random success or failure), compensation trigger |
| notification-service | 8085 | none | Kafka consumer only, logs "email sent" |

Keep REST endpoints minimal, except the 4 learning CRUD resources described in the next section. Required endpoints:

- user-service: `POST /auth/register`, `POST /auth/login`, `POST /auth/refresh`, plus Address CRUD
- product-service: Category, Product and Review CRUD (stock reserve and release happen through Kafka events and internal service methods, not new public endpoints)
- order-service: `POST /orders` (requires `Idempotency-Key` header), `GET /orders/{id}`
- payment-service: no public API needed (event driven), only actuator
- notification-service: no API, only actuator

## Learning CRUD APIs (the only full CRUD in the project)

These 4 resources are the exception to "minimal endpoints". Their purpose is to learn Spring Boot basics, JPA and Hibernate properly. Implement full CRUD for exactly these and nothing else.

| Resource | Service | Relationship to learn | Endpoints |
|---|---|---|---|
| Category | product-service | One-to-many with Product | `POST/GET/PUT/DELETE /categories`, `GET /categories/{id}` |
| Product | product-service | Many-to-one with Category, `@Version` | `POST/GET/PUT/DELETE /products`, `GET /products/{id}`, search and pagination |
| Review | product-service | Many-to-one with Product (reviewer is a plain `userId`, no cross-service FK) | `POST /products/{id}/reviews`, `GET /products/{id}/reviews`, `PUT/DELETE /reviews/{id}` |
| Address | user-service | Many-to-one with User, ownership checks | `POST/GET/PUT/DELETE /users/me/addresses`, `GET /users/me/addresses/{id}` |

Rules for these CRUD APIs:

- Build them first in each service (Phases 2 and 3), before any Kafka work
- Use the full layering: controller, service, repository, entity, DTO (records), MapStruct mapper
- Request and response DTOs are separate. Never return entities
- Validation with `@Valid` and constraint annotations, custom validator for at least one rule
- `PUT` is full update, add one `PATCH` on Product (price and stock only) to see the difference
- Correct status codes: 201 with `Location` header on create, 204 on delete, 404, 409 (conflict), 400 (validation)
- Pagination and sorting with `Pageable` on list endpoints, return a custom page response DTO
- Product search by name, category and price range using Spring Data derived queries, then `@Query` (JPQL), then `Specification` or Criteria API
- Soft delete on Product (`deleted` flag with `@SQLRestriction`), hard delete on Review
- Auditing fields (`createdAt`, `updatedAt`, `createdBy`) using `@EnableJpaAuditing` and a base `@MappedSuperclass`
- Address ownership: user can only access their own addresses (use `X-User-Id` from the gateway), return 404 for others
- Tests: `@WebMvcTest` for controllers, `@DataJpaTest` with Testcontainers Postgres for repositories, one `@SpringBootTest` per service

## JPA and Hibernate topics to practice (add notes to `docs/concepts.md`)

Practice each one on the CRUD resources above and write a short note with an interview question.

1. Entity lifecycle: transient, persistent, detached, removed. Persistence context and first-level cache
2. `save()` behavior: `persist` vs `merge`, dirty checking, why an update needs no explicit save inside a transaction
3. Relationships: `@OneToMany`, `@ManyToOne`, `@ManyToMany` (add a Tag many-to-many on Product as an experiment), owning side, `mappedBy`, `cascade`, `orphanRemoval`
4. Fetching: LAZY vs EAGER, `LazyInitializationException`, open-in-view and why to disable it (`spring.jpa.open-in-view=false`)
5. N+1 problem: reproduce it with Category to Products, see it in SQL logs, fix with `JOIN FETCH`, `@EntityGraph`, and batch size. Show query counts before and after
6. Transactions: `@Transactional`, propagation (REQUIRED, REQUIRES_NEW), isolation, rollback rules (checked vs unchecked), self-invocation pitfall, `readOnly = true`
7. Locking: optimistic (`@Version`, `ObjectOptimisticLockingFailureException`, 409 response) vs pessimistic (`@Lock(PESSIMISTIC_WRITE)`)
8. Equals and hashCode on entities, why not to use Lombok `@Data` on entities, `toString` causing lazy loading or infinite loops
9. DTO projections (interface and record based) vs entities for read queries
10. Enums (`@Enumerated(EnumType.STRING)`), `@Embedded` value object (for example `Money` or address fields), `@ElementCollection`
11. ID generation: `IDENTITY` vs `SEQUENCE`, UUID keys, effect on batch inserts
12. Batch inserts and updates, `flush`, `clear`, `saveAll` behavior
13. Indexes defined in Flyway, reading `EXPLAIN` for the search query
14. Show SQL in dev (`spring.jpa.show-sql` and `org.hibernate.SQL` debug logging with bind parameters) and keep it off in docker profile
15. Hibernate second-level cache and query cache (read about it, optional to implement)

## Main flow (choreography saga)

1. Client calls `POST /orders` through the gateway.
2. order-service saves order as PENDING and writes `order.created` to the outbox table in the same transaction.
3. Outbox relay publishes to Kafka.
4. product-service consumes `order.created`, reserves stock, publishes `stock.reserved` or `stock.failed`.
5. payment-service consumes `stock.reserved`, processes payment, publishes `payment.completed` or `payment.failed`.
6. order-service consumes results: `payment.completed` sets CONFIRMED. `stock.failed` or `payment.failed` sets CANCELLED.
7. On `payment.failed`, product-service consumes it and releases the reserved stock (compensation).
8. notification-service consumes final order events and logs a message.

## Kafka rules

- Topics: `order.created`, `stock.reserved`, `stock.failed`, `payment.completed`, `payment.failed`, `order.confirmed`, `order.cancelled`
- Use `orderId` as the message key so events of one order stay ordered on one partition
- 3 partitions per topic, replication factor 1 (single broker locally)
- Event envelope: `eventId` (UUID), `eventType`, `version`, `occurredAt`, `correlationId`, `payload`
- Producers: `acks=all`, `enable.idempotence=true`
- Consumers: manual ack, `enable.auto.commit=false`
- Every consumer must be idempotent using a `processed_events` table (check `eventId` before handling)
- Retries with exponential backoff, then dead letter topic named `<topic>.DLT`
- Start with JSON serialization. Avro and Schema Registry is a later phase

## Patterns that must be implemented

1. Saga with compensation (above)
2. Transactional Outbox (order-service first, then product-service and payment-service)
3. Idempotent consumers (processed_events table)
4. Idempotent API (`Idempotency-Key` on `POST /orders`)
5. Optimistic locking (`@Version`) on product stock, with retry on conflict
6. Database per service
7. Cache-aside with Redis in product-service (`@Cacheable`, TTL, eviction on update)
8. Circuit breaker, retry, timeout (Resilience4j) on any synchronous call
9. Rate limiting at the gateway (Redis token bucket)
10. Correlation ID propagated through HTTP headers and Kafka headers, added to logs via MDC

## Spring Boot standards (all services)

- Package layout: `controller`, `service`, `repository`, `entity`, `dto`, `mapper`, `config`, `exception`, `event`
- Never expose entities from controllers. Use DTOs (records) and MapStruct
- Bean validation with `@Valid` on request bodies
- Global exception handling with `@RestControllerAdvice` returning a consistent error JSON (`timestamp`, `status`, `message`, `path`, `correlationId`)
- Constructor injection only, no field `@Autowired`
- Config via `application.yml` plus env vars. No secrets in code
- Profiles: `default` (local) and `docker`
- Flyway for all schema changes. `spring.jpa.hibernate.ddl-auto=validate`
- Pagination on list endpoints
- Avoid N+1 queries (use fetch joins or entity graphs, and document where)
- Actuator enabled: health (liveness and readiness), info, prometheus
- Graceful shutdown enabled
- Structured JSON logging with trace ID and correlation ID
- Use Lombok sparingly (getters, builders). Prefer records for DTOs and events

## Security

- user-service issues JWT (access 15 min, refresh 7 days), BCrypt for passwords
- Gateway validates JWT and forwards `X-User-Id` and `X-User-Roles` headers to downstream services
- Downstream services trust only requests coming from the gateway (internal network in Docker). Do not expose service ports in docker-compose except the gateway, Kafka UI and observability tools
- Roles: `USER`, `ADMIN`

## Docker rules

- Each service has a multi-stage Dockerfile (build with a Gradle JDK 21 image or the wrapper, run with a slim JRE 21 image, non-root user). Copy `build.gradle`, `settings.gradle` and the wrapper first so dependency layers are cached, then copy `src`. Build with `./gradlew bootJar -x test`
- `docker-compose.yml` must include: postgres, redis, kafka (KRaft), kafka-ui, zipkin, prometheus, grafana, and all services
- Healthchecks on postgres, redis and kafka. Services use `depends_on` with `condition: service_healthy`
- Services talk to each other by compose service name (Docker DNS), no hardcoded IPs
- Postgres init script creates all databases: users_db, products_db, orders_db, payments_db
- Use named volumes for Postgres data
- Config passed through environment variables in compose

## Kubernetes (Phase 12, after everything works in docker-compose)

Goal: deploy the same system to a local Kubernetes cluster and learn the essential concepts hands on. Docker-compose stays as the primary dev setup. Kubernetes is an additional deployment target.

### Tooling

- Local cluster: `kind` (or minikube). Load images with `kind load docker-image <name>`, no registry needed
- `kubectl` for all operations, Kustomize (built into kubectl) for environment overlays
- Helm only for third-party charts if needed (ingress-nginx, Prometheus stack). Own services use plain YAML plus Kustomize
- Optional later: Strimzi operator for Kafka, Argo CD for GitOps

### Folder layout

```
k8s/
├── base/
│   ├── namespace.yaml
│   ├── infra/            (postgres, redis, kafka, zipkin)
│   ├── user-service/     (deployment, service, configmap, secret)
│   ├── product-service/
│   ├── order-service/
│   ├── payment-service/
│   ├── notification-service/
│   ├── api-gateway/
│   ├── ingress.yaml
│   └── kustomization.yaml
└── overlays/
    ├── local/            (kind: 1 replica, small limits)
    └── prod-like/        (2+ replicas, HPA, stricter limits)
```

### Resources every service must have

- `Deployment` with `replicas`, rolling update strategy (`maxUnavailable: 0`, `maxSurge: 1`)
- `Service` (ClusterIP). Only the gateway is exposed, through an `Ingress`
- `ConfigMap` for non-secret config, `Secret` for DB passwords and JWT key (fake values, never committed real ones)
- Probes using Actuator: `startupProbe`, `livenessProbe` (`/actuator/health/liveness`), `readinessProbe` (`/actuator/health/readiness`)
- `resources.requests` and `resources.limits` for CPU and memory. Set JVM flags for containers (`-XX:MaxRAMPercentage=75`)
- `securityContext`: run as non-root, read-only root filesystem where possible
- `terminationGracePeriodSeconds` aligned with Spring graceful shutdown, plus a `preStop` sleep so traffic drains before the pod stops
- Labels: `app`, `part-of`, `version`
- Config injected as env vars from ConfigMap and Secret (Spring relaxed binding)

### Infra in Kubernetes

- Postgres: `StatefulSet` + `PersistentVolumeClaim` + headless `Service`. Init job or init script creates the four databases
- Kafka: single-broker KRaft `StatefulSet` with PVC and a headless Service. Advertised listeners must use the in-cluster DNS name
- Redis: simple `Deployment` or `StatefulSet`
- Use `Job` for one-off tasks (topic creation)

### Concepts to implement and explain (add each to `docs/concepts.md`)

1. Pod, ReplicaSet, Deployment, and how rolling updates and rollbacks work (`kubectl rollout undo`)
2. Service types (ClusterIP, NodePort, LoadBalancer), DNS (`service.namespace.svc.cluster.local`), Ingress
3. ConfigMap vs Secret, and why Secrets are only base64, not encrypted
4. Liveness vs readiness vs startup probes, and what goes wrong if misconfigured
5. Requests vs limits, QoS classes, OOMKilled, CPU throttling, JVM in containers
6. StatefulSet vs Deployment, PV, PVC, StorageClass
7. Horizontal Pod Autoscaler on order-service (CPU based, then try Kafka lag based with KEDA as optional)
8. Namespaces, labels, selectors
9. Graceful shutdown and pod disruption (`PodDisruptionBudget`)
10. NetworkPolicy: only gateway can reach services, only services can reach DB
11. RBAC basics and ServiceAccounts
12. Debugging: `kubectl describe`, `logs`, `logs --previous`, `exec`, `port-forward`, `get events`, CrashLoopBackOff, ImagePullBackOff, Pending pods

### Hands-on experiments (do and document results)

- Kill a pod and watch Kubernetes recreate it
- Scale `order-service` to 3 replicas and confirm Kafka consumer group rebalances (partitions split across pods)
- Deploy a broken image and roll back
- Break the readiness probe and see traffic stop
- Set a low memory limit and trigger OOMKilled
- Run a load test and watch HPA add pods
- Drain a node (if multi-node kind cluster) and observe rescheduling

### Definition of done for Phase 12

- `kubectl apply -k k8s/overlays/local` brings the full system up on kind
- All pods Ready, a full order flow works through the Ingress
- Probes, resources, ConfigMaps and Secrets set for every service
- HPA works on at least one service
- README has the exact commands (create cluster, load images, apply, port-forward, teardown)

## Testing

- Unit tests for service layer (Mockito)
- Integration tests with Testcontainers (Postgres, Kafka) for order-service and product-service
- At least one test per pattern: idempotent consumer, outbox publish, optimistic lock conflict, saga compensation
- Tests must pass with `./gradlew test` inside each service folder

## Build order (follow strictly, finish each phase before the next)

1. **Infra**: docker-compose with Postgres, Redis, Kafka, Kafka UI. Verify containers start
2. **user-service**: register, login, JWT, Flyway, exception handling, Address CRUD (JPA relationship with User), tests
3. **product-service**: Category, Product and Review CRUD, pagination, search, soft delete, auditing, N+1 experiment, Redis cache, optimistic locking stock methods, tests
4. **api-gateway**: routes, JWT filter, correlation ID filter
5. **order-service (sync version)**: call product-service with Resilience4j to see the coupling problem
6. **Kafka saga**: replace sync call with events, add stock.reserved and stock.failed
7. **payment-service**: fake payment, payment events, compensation
8. **Outbox, idempotency, retries and DLT**
9. **notification-service**
10. **Observability**: tracing, Prometheus, Grafana dashboard, consumer lag
11. **Extras (optional)**: rate limiting, Avro and Schema Registry, Debezium, CQRS read model, GitHub Actions CI
12. **Kubernetes**: see the Kubernetes section. Deploy everything to a local kind cluster with Kustomize, probes, HPA and the listed experiments

## How Claude should work in this repo

- Work on one phase at a time. State the phase at the start and what will be built
- Do not implement endpoints or features not listed here. Ask first
- After each phase, give a short summary and the exact commands to run and verify (for example `docker compose up -d --build` and a curl example)
- Add short comments only where a pattern is being demonstrated (for example "// Outbox: written in same transaction as order")
- Keep code simple and readable. This is for learning, not abstraction for its own sake
- When a concept is introduced, add a 3 to 5 line note in `docs/concepts.md` explaining what it is, why it is used, and a likely interview question
- After every change, add the detailed explanation and interview scenarios to `docs/interview-guide.md` (see "After every change" near the top)
- Never put secrets or real credentials in code or compose files. Use clearly fake local defaults
- Do not create extra services beyond the six listed
- Use no em dashes in docs and comments

## Definition of done per service

- Builds with `./gradlew clean build`
- Starts in Docker and passes its health check
- Flyway migrations apply cleanly
- Tests pass
- Logs include correlation ID
- Documented in README (ports, endpoints, events produced and consumed)

## Interview checklist (tick as implemented)

- [ ] 4 CRUD APIs with DTOs, validation, pagination, correct status codes
- [ ] JPA relationships, N+1 reproduced and fixed
- [ ] Entity lifecycle and dirty checking explained
- [ ] `@Transactional` propagation and self-invocation pitfall
- [ ] Specification or Criteria search query
- [ ] Saga with compensation
- [ ] Transactional outbox
- [ ] Idempotent consumer
- [ ] Idempotent POST with idempotency key
- [ ] Kafka retries and DLT
- [ ] Partition key and ordering explained
- [ ] Consumer groups and scaling (run 2 instances of one consumer)
- [ ] Optimistic locking on stock
- [ ] Redis cache-aside
- [ ] JWT with refresh
- [ ] Circuit breaker and retry
- [ ] Gateway rate limiting
- [ ] Distributed tracing across services
- [ ] Metrics dashboard
- [ ] Testcontainers integration tests
- [ ] Multi-stage Dockerfiles and healthchecks
- [ ] Kubernetes Deployment, Service, Ingress, ConfigMap, Secret
- [ ] Liveness, readiness and startup probes
- [ ] Resource requests and limits, OOMKilled explained
- [ ] StatefulSet with PVC for Postgres and Kafka
- [ ] HPA scaling and Kafka consumer rebalance on scale
- [ ] Rolling update and rollback
- [ ] NetworkPolicy
