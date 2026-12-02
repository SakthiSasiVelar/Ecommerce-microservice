# E-commerce microservices (learning project)

See [CLAUDE.md](CLAUDE.md) for the goals, rules and build order.

## Current status

| Phase | Status |
|---|---|
| 1. Infra | Partial: Postgres only |
| 2. user-service | Started: Address CRUD and the users table. Register, login and JWT are next |
| 3. product-service | Started: Category, Product and Review CRUD. N+1 experiment, Redis cache and stock methods are next |

All four learning CRUD resources from CLAUDE.md are implemented: Category, Product, Review, Address.

## Run locally

Secrets live in a local `.env` file that git ignores. Create it from the template and type your own password:

```bash
cp .env.example .env
# edit .env: set POSTGRES_PASSWORD and DB_PASSWORD to the same value

docker compose up -d --wait postgres         # reads .env automatically, Postgres on localhost:5434
cd product-service && ./gradlew bootRun       # imports ../.env, needs JDK 21, listens on :8082
cd user-service && ./gradlew bootRun          # second terminal, listens on :8081
```

Or run everything in containers: `docker compose up -d --build --wait` (see [docs/docker-deployment-guide.md](docs/docker-deployment-guide.md)).

An exported shell variable overrides the same name in `.env`. Postgres keeps the password it was first created with. If you change `POSTGRES_PASSWORD` later, reset the volume with `docker compose down -v`.

Run the tests in each service folder (Docker must be running, Testcontainers starts its own Postgres):

```bash
cd product-service && ./gradlew clean build
cd user-service && ./gradlew clean build
```

## product-service (port 8082, database products_db)

| Method | Path | Success | Errors |
|---|---|---|---|
| POST | `/categories` | 201 + `Location` | 400 validation, 409 duplicate name |
| GET | `/categories?page=0&size=20&sort=name` | 200 | 400 unknown sort field |
| GET | `/categories/{id}` | 200 | 404 |
| PUT | `/categories/{id}` | 200 | 400, 404, 409 |
| DELETE | `/categories/{id}` | 204 | 404, 409 when products still use it |
| POST | `/products` | 201 + `Location` | 400, 404 unknown category |
| GET | `/products?name=&categoryId=&minPrice=&maxPrice=&page=&size=&sort=` | 200 | 400 (for example `minPrice` above `maxPrice`) |
| GET | `/products/{id}` | 200 | 404 (also for soft-deleted products) |
| PUT | `/products/{id}` | 200, full update | 400, 404, 409 concurrent update |
| PATCH | `/products/{id}` | 200, only `price` and `stock` | 400, 404, 409 |
| DELETE | `/products/{id}` | 204, soft delete | 404 |
| POST | `/products/{id}/reviews` (header `X-User-Id`) | 201 + `Location` | 400, 404 unknown product |
| GET | `/products/{id}/reviews` | 200, newest first | 404 |
| PUT | `/reviews/{id}` | 200 | 400, 404 |
| DELETE | `/reviews/{id}` | 204, hard delete | 404 |

Events produced and consumed: none yet.

```bash
curl -i -X POST localhost:8082/categories -H 'Content-Type: application/json' -d '{"name":"Phones"}'
curl -i -X POST localhost:8082/products -H 'Content-Type: application/json' \
  -d '{"name":"Budget phone","price":99.00,"stock":10,"categoryId":1}'
curl -i -X PATCH localhost:8082/products/1 -H 'Content-Type: application/json' -d '{"stock":3}'   # version goes 0 -> 1
curl 'localhost:8082/products?name=phone&maxPrice=100&sort=price,desc'
curl -i -X POST localhost:8082/products/1/reviews -H 'X-User-Id: 42' -H 'Content-Type: application/json' \
  -d '{"rating":5,"comment":"Great"}'
curl -i -X DELETE localhost:8082/products/1     # soft delete: the row stays with deleted = true
curl -i localhost:8082/products/1               # 404
```

## user-service (port 8081, database users_db)

| Method | Path | Success | Errors |
|---|---|---|---|
| POST | `/users/me/addresses` | 201 + `Location` | 400, 404 unknown user |
| GET | `/users/me/addresses` | 200, only the caller's addresses | 400 |
| GET | `/users/me/addresses/{id}` | 200 | 404, also for another user's address |
| PUT | `/users/me/addresses/{id}` | 200 | 400, 404 |
| DELETE | `/users/me/addresses/{id}` | 204 | 404 |

Every address endpoint needs the `X-User-Id` header. The gateway will set it from the JWT later. Until then you send it yourself.

`POST /auth/register` does not exist yet, so create a test user directly in the database. The hash is a placeholder because nobody logs in yet:

```bash
docker exec ecommerce-postgres psql -U postgres -d users_db -c \
  "INSERT INTO users (email, password_hash, role, created_at, updated_at, created_by)
   VALUES ('ana@example.com', 'placeholder-until-register-exists', 'USER', now(), now(), 'manual') RETURNING id"

curl -i -X POST localhost:8081/users/me/addresses -H 'X-User-Id: 1' -H 'Content-Type: application/json' \
  -d '{"street":"12 MG Road","city":"Chennai","postalCode":"600001","country":"IN"}'
curl localhost:8081/users/me/addresses -H 'X-User-Id: 1'
curl -i localhost:8081/users/me/addresses/1 -H 'X-User-Id: 2'   # 404: not your address
```

Events produced and consumed: none yet.
