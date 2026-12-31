# E-Commerce Backend

A RESTful e-commerce backend built with Java and Spring Boot. It demonstrates layered backend architecture, REST APIs, JPA persistence, relational entity relationships, cart operations, stock management, and checkout/order processing.

## Tech Stack
- Java 17
- Spring Boot
- Spring Data JPA
- MySQL
- REST APIs
- Maven

## Features
- User creation, retrieval, and deletion
- Product CRUD and name search
- Shopping cart creation and item management
- Stock validation when adding items to a cart
- Checkout directly from the cart
- Automatic stock reduction after checkout
- Order retrieval by ID or user
- Order status updates
- Request validation and centralized exception handling

## Architecture
The application follows a layered structure:

`Controller -> Service -> Repository -> MySQL`

Controllers handle HTTP requests, services contain business logic, repositories handle persistence through Spring Data JPA, and MySQL stores application data.

## Database Setup
1. Create a MySQL database named `ecommerce_db`.
2. Set these environment variables if your MySQL credentials differ from the defaults:

```text
DB_URL=jdbc:mysql://localhost:3306/ecommerce_db
DB_USERNAME=root
DB_PASSWORD=root
```

3. Run the application with Maven:

```bash
mvn spring-boot:run
```

The API starts on `http://localhost:8080`.

## Main Endpoints

### Users
- `GET /api/users`
- `GET /api/users/{id}`
- `POST /api/users`
- `DELETE /api/users/{id}`

Example:
```json
{"name":"Pardhav","email":"pardhav@example.com"}
```

### Products
- `GET /api/products`
- `GET /api/products/{id}`
- `GET /api/products/search?name=phone`
- `POST /api/products`
- `PUT /api/products/{id}`
- `DELETE /api/products/{id}`

Example:
```json
{"name":"Wireless Headphones","price":2499.0,"stock":20}
```

### Cart
- `POST /api/carts/{userId}`
- `GET /api/carts/{userId}/items`
- `POST /api/carts/{userId}/items?productId=1&quantity=2`
- `PATCH /api/carts/items/{itemId}?quantity=3`
- `DELETE /api/carts/items/{itemId}`

### Orders
- `POST /api/orders/checkout/{userId}`
- `GET /api/orders`
- `GET /api/orders/{id}`
- `GET /api/orders/user/{userId}`
- `PATCH /api/orders/{id}/status?status=SHIPPED`

## Project Structure

```text
src/main/java/com/pardhavsai/ecommerce
├── controller
├── entity
├── exception
├── repository
└── service
```

## Testing
Run the test suite with:

```bash
mvn test
```

The full integration suite uses a uniquely named in-memory H2 database in MySQL compatibility mode, a random test-only signing secret, real registration/login requests and signed Bearer tokens. It does not need a running MySQL server or your development database. Run just this suite with `mvn -Dtest=JwtDatabaseIntegrationTests test`. H2 does not replace a production MySQL compatibility test.

## Future Improvements
- DTOs for API request/response models
- Pagination for product and order queries
- Run integration tests against a dedicated MySQL instance as well

## Authentication (JWT)
Before starting, set JWT_SECRET to a Base64-encoded random secret of at least 32 bytes (for example, generate with openssl rand -base64 32). Keep it outside Git. The application intentionally refuses to start without a valid secret.

POST /api/auth/register with name, email and password (8–72 UTF-8 bytes). Registration always creates a USER. POST /api/auth/login with email and password returns accessToken, tokenType and expiresIn (3600 seconds). Send Authorization: Bearer <accessToken> on protected requests. Use HTTPS outside local development.

Product GET requests are public. Product writes, user management, listing all orders and changing order status require ADMIN. Cart operations and checkout require ownership; individual orders can also be read by admins. Password hashes are excluded from JSON. Roles are looked up on each authenticated request using the immutable database user ID in the JWT subject; tokens without expiration, expired tokens, invalid signatures and untrusted issuers are rejected. Tokens issued before this change (email-based subjects) require re-login.

For local admin setup, register a new account normally, then have a trusted database administrator update that account's role to ADMIN in the users table. Never expose role assignment publicly. Existing users have no password hash or role and cannot log in until securely migrated; use a fresh development database or implement a verified password enrollment process. The legacy admin-only POST /api/users creates a non-login record; use registration for login-capable accounts. Back up existing data before schema updates.

No refresh tokens, password reset, rate limiting or token revocation list are implemented. Rotate the signing secret if compromised.
