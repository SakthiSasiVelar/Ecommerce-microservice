# Docker deployment guide for product-service and user-service

Goal: run product-service as a container next to Postgres, using only `docker compose`. Step 9 repeats the pattern for user-service.

Status: the files from Steps 1 to 3 exist ([.dockerignore](../product-service/.dockerignore), [Dockerfile](../product-service/Dockerfile), and the `product-service` entry in [docker-compose.yml](../docker-compose.yml)). Read those steps to understand the files, then run the commands yourself from Step 4.
Rules this follows come from CLAUDE.md: multi-stage build, non-root user, dependency layer caching, healthcheck ordering, no secrets in files.

## The big picture first

Right now you run the app on your laptop (`./gradlew bootRun`) and it talks to Postgres through a published port. After this guide both run as containers on a private Docker network. The most important idea in the whole guide:

> Inside a container, `localhost` means that container itself, not your laptop and not other containers.

So the app must reach Postgres by its compose service name (`postgres`), on the port Postgres listens on inside the network (`5432`). The `5434` mapping only exists for programs on your laptop. `application-docker.yml` already has this URL, which is why that profile exists.

```
Laptop ──5434──► [ postgres :5432 ] ◄──5432── [ product-service :8082 ] ◄──8082── Laptop (curl)
                  private compose network (DNS: "postgres", "product-service")
```

## Step 1: Create `product-service/.dockerignore`

```
build/
.gradle/
.git/
.idea/
.vscode/
```

**Why.** `docker build` sends the folder (the build context) to Docker. Without this, your local `build/` and `.gradle/` are uploaded and can overwrite or poison the build inside the image. It also makes builds faster, and it keeps stale local artifacts out of the image.

## Step 2: Create `product-service/Dockerfile`

```dockerfile
# ---- Stage 1: build the jar ----
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

# Layers go from least to most often changed, so each download stays cached as long as possible

# Gradle itself: downloaded again only when the wrapper version changes
COPY gradlew ./
COPY gradle gradle
# COPY keeps the file mode from the host, and a Windows checkout or zip download can lose the executable bit
RUN chmod +x gradlew
RUN ./gradlew --version --no-daemon

# Libraries: downloaded again only when the build files change
COPY settings.gradle build.gradle ./
RUN ./gradlew dependencies --no-daemon

# Source changes often, so it comes after the dependency layer
COPY src src
RUN ./gradlew bootJar -x test --no-daemon

# ---- Stage 2: small runtime image ----
FROM eclipse-temurin:21-jre
RUN useradd --system --create-home appuser
USER appuser
WORKDIR /app

# The "-SNAPSHOT.jar" pattern skips the "-plain.jar" that Gradle also builds
COPY --from=build /workspace/build/libs/*-SNAPSHOT.jar app.jar

EXPOSE 8082
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
```

**Why each part.**

| Part | Reason |
|---|---|
| Two stages | The JDK, Gradle and your source are only needed to build. The final image keeps just a JRE and the jar, so it is smaller and has less attack surface. |
| Copy order: wrapper, then build files, then `src` | Docker caches each instruction as a layer and reuses it if its inputs did not change. Once one layer is rebuilt, every layer after it is rebuilt too. So files go from least to most often changed: the Gradle version almost never, dependencies sometimes, code constantly. Editing a Java file reuses both download layers, so rebuilds take seconds instead of minutes. |
| `RUN chmod +x gradlew` | `COPY` keeps the file permissions from your machine. `gradlew` is executable on your Mac, but a checkout on Windows or a zip download can lose that bit, and the next line then fails with `Permission denied`. This makes the build work no matter where the files came from. |
| `./gradlew --version` | The image has Java but no Gradle. The wrapper reads `gradle/wrapper/gradle-wrapper.properties` and downloads that exact Gradle version. `--version` does nothing else, so this layer holds only Gradle. Without this split, Gradle and the libraries share one layer, and adding a dependency would download Gradle again (over 100 MB) for no reason. |
| `./gradlew dependencies` | Downloads every library in `build.gradle` into its own cached layer, on top of the Gradle layer. |
| `-x test` | Tests need Docker themselves (Testcontainers) and there is no Docker inside a build stage. Run tests with `./gradlew build` on your laptop or in CI. |
| `*-SNAPSHOT.jar` | `build/libs` has two jars, `...SNAPSHOT.jar` (runnable) and `...SNAPSHOT-plain.jar` (no dependencies). `COPY *.jar app.jar` would match both and fail. |
| `USER appuser` | If someone exploits the app, they are not root inside the container. Kubernetes security policies later will often require non-root. |
| `ENTRYPOINT` in exec form (JSON array) | Java becomes PID 1 and receives `SIGTERM` directly, so Spring's graceful shutdown runs. The shell form (`ENTRYPOINT java -jar ...`) starts `/bin/sh` as PID 1, which often does not forward the signal, and Docker kills the app after 10 seconds. |
| `MaxRAMPercentage=75` | The JVM sizes its heap from the container memory limit. Leaves room for metaspace, threads and native memory so the container is not OOM killed. |

## Step 3: Add the service to `docker-compose.yml`

Add this under `services:` (same level as `postgres`):

```yaml
  product-service:
    build: ./product-service
    container_name: ecommerce-product-service
    environment:
      SPRING_PROFILES_ACTIVE: docker
      DB_USERNAME: ${POSTGRES_USER:-postgres}
      DB_PASSWORD: ${POSTGRES_PASSWORD:?Set POSTGRES_PASSWORD in your shell}
    ports:
      - "127.0.0.1:8082:8082"
    depends_on:
      postgres:
        condition: service_healthy
```

**Why each part.**

| Part | Reason |
|---|---|
| `build: ./product-service` | Compose builds the image from the Dockerfile in that folder. |
| `SPRING_PROFILES_ACTIVE: docker` | Activates `application-docker.yml`: database host `postgres`, SQL logging off. |
| `DB_PASSWORD: ${POSTGRES_PASSWORD...}` | Compose fills this from your `.env` (or your shell). The password is never written in the compose file. Inside the container it is a real environment variable, so the optional `../.env` import in `application.yml` finds no file and is simply skipped. |
| `DB_USERNAME: ${POSTGRES_USER:-postgres}` | Reads the same variable as the `postgres` service. If you ever change `POSTGRES_USER` in `.env`, the app follows automatically instead of still logging in as `postgres` and failing. |
| No `DB_URL` | The docker profile already defaults the URL to `postgres:5432`. |
| `condition: service_healthy` | Waits for the Postgres healthcheck, not just for the container to start. Plain `depends_on` would let the app start first and crash on connect. |
| `ports` on 8082 | Only so you can `curl` it from your laptop. CLAUDE.md says services should not be exposed except the gateway. Remove this line when the gateway exists. |

## Step 4: Build and start

```bash
# POSTGRES_PASSWORD comes from your .env file (cp .env.example .env), compose reads it automatically
docker compose build product-service
docker compose up -d --wait
docker compose ps
docker compose logs -f product-service     # Ctrl+C stops following, not the container
```

Stop any `./gradlew bootRun` on your laptop first, otherwise port 8082 is taken.

If you used a different password before, Postgres keeps the old one. Run `docker compose down -v` once to reset the volume (this deletes the data).

## Step 5: Verify it works

```bash
curl localhost:8082/actuator/health/readiness
curl -i -X POST localhost:8082/categories -H 'Content-Type: application/json' -d '{"name":"Books"}'
curl localhost:8082/categories
docker exec ecommerce-postgres psql -U postgres -d products_db -c 'select id,name from category'
```

Also check these on purpose, each one proves a decision:

| Check | Command | What you should see |
|---|---|---|
| Non-root | `docker exec ecommerce-product-service whoami` | `appuser` |
| SQL logging off in docker profile | `docker compose logs product-service \| grep -c "org.hibernate.SQL"` | `0` |
| Flyway ran in the container | `docker compose logs product-service \| grep -i flyway` | migration applied lines |
| Image size | `docker images \| grep product` | much smaller than a JDK plus Gradle image |

## Step 6: Prove data survives, and shutdown is graceful

```bash
docker compose restart product-service     # data stays, it lives in the Postgres volume
curl localhost:8082/categories             # your category is still there

docker compose stop product-service
docker compose logs product-service | tail -5   # look for the graceful shutdown messages
```

If the stop takes about 10 seconds and the container shows exit code 137, the signal did not reach Java (check you used the exec form in `ENTRYPOINT`).

## Step 7: Prove the cache layers work

Change one line in any Java file, then:

```bash
docker compose build product-service
```

In the output, the `--version` and `dependencies` steps should say `CACHED`. Only the `COPY src` and `bootJar` steps re-run. Then add a dependency in `build.gradle` and rebuild: `--version` should still say `CACHED` (no Gradle download), while `dependencies` runs again. That is the lesson: one layer per kind of change.

## Step 8: Clean up

```bash
docker compose down        # removes containers, keeps the data volume
docker compose down -v     # also deletes the database data
```

## Step 9: user-service, the same pattern a second time

Status: [user-service/Dockerfile](../user-service/Dockerfile), [user-service/.dockerignore](../user-service/.dockerignore) and the `user-service` entry in [docker-compose.yml](../docker-compose.yml) exist. They were written, not built or run.

Only three things differ from product-service, so Steps 1 to 3 explain every line:

| Part | product-service | user-service | Why it differs |
|---|---|---|---|
| `EXPOSE` and published port | 8082 | 8081 | Port table in CLAUDE.md |
| Database in `application-docker.yml` | `products_db` | `users_db` | Database per service. The init script already created `users_db` when the volume was first made |
| `container_name` | `ecommerce-product-service` | `ecommerce-user-service` | Readable names in `docker ps` and logs |

The Dockerfile is a copy on purpose. Services share no code, and a shared base Dockerfile would couple their release cycles. A real team would put the common part in a shared base image or a CI template instead.

```bash
docker compose build user-service
docker compose up -d --wait
curl localhost:8081/actuator/health/readiness
docker exec ecommerce-postgres psql -U postgres -d users_db -c '\dt'   # users, address, flyway_schema_history
```

If `users_db` does not exist (`FATAL: database "users_db" does not exist`), the volume was created before the init script listed it. Either `docker exec ecommerce-postgres psql -U postgres -c 'CREATE DATABASE users_db'` or reset with `docker compose down -v` (this deletes all data).

## Troubleshooting table

| Symptom | Cause | Fix |
|---|---|---|
| `Connection refused` to `localhost:5434` in logs | Container used the laptop URL | Make sure `SPRING_PROFILES_ACTIVE=docker` is set |
| `password authentication failed` | Volume was created with a different password | `docker compose down -v`, start again |
| `required variable POSTGRES_PASSWORD is missing` | No `.env` file, or `POSTGRES_PASSWORD=` is empty in it | `cp .env.example .env` and fill in the password |
| Build fails at `COPY ... *.jar` | Two jars matched | Use `*-SNAPSHOT.jar` as shown |
| `port is already allocated` on 8082 | `bootRun` or another container still running | Stop it, or `lsof -i :8082` |
| Container starts then exits | Read the reason | `docker compose logs product-service` |
| Healthcheck for the app itself | Not added in this guide | See "Known gaps" |

## Interview scenarios and how to answer

**Q: Why a multi-stage Dockerfile?**
Say: "The build needs a JDK, Gradle and source. The runtime only needs a JRE and the jar. Multi-stage lets me build in one stage and copy only the jar into a small final image, so the image is smaller, pulls faster, and has less in it to attack. In this project the final stage is a JRE image running as a non-root user." Follow-up: "What else shrinks it?" Say: Spring Boot layered jars, `jlink` custom runtimes, distroless images, or building a native image, each with a trade-off in debuggability.

**Q: How do you make Docker builds fast?**
Say: "Layer caching. Docker reuses a layer if the instruction and its inputs are unchanged, but once a layer changes everything after it rebuilds. So I copy `build.gradle` and download dependencies first, and copy `src` later. A code change then reuses the dependency layer." Example: I verified `CACHED` on the dependency step after editing one Java file.

**Q: My app in a container cannot connect to the database on localhost. Why?**
Say: "Each container has its own network namespace, so `localhost` is the container itself. On a compose network I use the service name, which Docker's internal DNS resolves, and the container port, not the published host port. In my setup the laptop uses 5434 and the containers use `postgres:5432`."

**Q: `depends_on` versus healthcheck?**
Say: "`depends_on` alone only orders container start. With `condition: service_healthy` compose waits for the dependency's healthcheck. Even so, the app should retry its connection, because in Kubernetes there is no such ordering. There I use readiness probes and the app retries."

**Q: Why run as non-root?**
Say: "Least privilege. A container escape or an exploited app has far fewer rights. Container runtimes and Kubernetes policies often require it, and with a read-only filesystem it is a cheap defense in depth."

**Q: Why exec form for `ENTRYPOINT`?**
Say: "So the JVM is PID 1 and gets `SIGTERM` from `docker stop`. Then Spring's graceful shutdown finishes in-flight requests. In shell form `sh` is PID 1 and may not pass the signal, so Docker waits for the timeout and kills it with `SIGKILL`, cutting requests." Example: the compose logs show the shutdown messages when I stop it.

**Q: How do you set JVM memory in a container?**
Say: "Modern JVMs read the cgroup limit. I set `-XX:MaxRAMPercentage=75` so the heap is a share of the container limit, leaving room for metaspace, thread stacks and native memory. If I set the heap to 100 percent the kernel OOM kills the container, which shows up as exit code 137 or `OOMKilled`."

**Q: How do you handle secrets in Docker?**
Say: "Never in the image or in git, because image layers keep them forever and anyone with the image can read them. Locally I pass them as environment variables from my shell. In production I would use Docker or Kubernetes secrets or a secrets manager. Environment variables are still visible with `docker inspect`, so they are not the final answer."

**Q: Image tags: why not `latest`?**
Say: "`latest` is a moving target, so builds are not reproducible and a rollback is unclear. I pin versions, for example `postgres:17`, and tag my own images with a version or git SHA."

## Known gaps (mention these yourself)

- **No container healthcheck for the app.** To add one you need a tool inside the image to call `/actuator/health/liveness`. I have not checked whether the `eclipse-temurin:21-jre` image includes `curl`. Test it with `docker run --rm eclipse-temurin:21-jre which curl` before relying on it. In Kubernetes you use probes instead, so this matters mostly for compose.
- **Port 8082 is exposed to the laptop.** Remove it once the gateway is the entry point.
- **Image runs as the Postgres superuser** through the default `DB_USERNAME`. A real setup uses a per-service database role.
- **Base images are not scanned or pinned by digest.** Production would pin digests and scan images.
- **Tag `eclipse-temurin:21-jdk` was not pulled by me.** If it fails to resolve, check the tags on Docker Hub and use the closest 21 JDK or JRE tag.
