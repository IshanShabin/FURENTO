# FURENTO

[![CI](https://github.com/IshanShabin/FURENTO/actions/workflows/ci.yml/badge.svg)](https://github.com/IshanShabin/FURENTO/actions/workflows/ci.yml)

FURENTO is a full-stack furniture rental platform built as a portfolio project. Customers browse furniture, build a rental order, pay online or on delivery, and track it through to return. Administrators manage the catalog and move rentals through their lifecycle.

## Features

### Customers

- Browse and search furniture by category, with filtering, pagination, pricing, stock and reviews.
- Choose quantity and rental duration (1, 3, 6 or 12 months) and add items to a cart.
- Check out with a delivery address and pay online (UPI or card through Razorpay) or choose cash on delivery.
- Follow orders from a dashboard: status, due date, overdue badge, penalties and refund status.
- Cancel eligible pending orders; paid online orders can receive full refunds when refunds are enabled.
- View and print a tax invoice for every order.
- Automated HTML email notifications for registration, rental orders, successful payments, rental approvals, cancellations and returns.
- Scheduled email reminders for upcoming, due-today and overdue rentals.

### Administrators

- Create, edit and delete categories.
- Add, edit and delete furniture, with JPG or PNG image uploads (up to 5 MB each).
- Review incoming rentals: accept, cancel, or mark as returned.
- Record damage penalties with an amount and description when processing returns, and mark outstanding penalties paid.
- Track automated Razorpay refunds for cancelled paid orders.
- See an operations dashboard with pending and active rentals, available items and low stock.

## Rental lifecycle

| Status      | What it means                                | Can move to           |
| ----------- | -------------------------------------------- | --------------------- |
| `PENDING`   | Order placed, waiting for the admin          | `ACTIVE`, `CANCELLED` |
| `ACTIVE`    | Delivered. Start and end dates are set       | `RETURNED`            |
| `RETURNED`  | Items collected and put back in stock        | none                  |
| `CANCELLED` | Cancelled before delivery. Stock is restored | none                  |

- Accepting an order sets each item's start and end date, marks the delivery as delivered, and marks a cash-on-delivery payment as paid.
- An order shows **OVERDUE** when it is `ACTIVE` and past its latest end date. This is calculated, not stored.
- Returns are per order. An order that mixes rental durations is due on its latest end date, so the overdue badge and late fees start after that date.
- **Late fees:** when an overdue order is marked returned, the app records a late fee of one day's rent (monthly price / 30) per unit for each day late. It appears on the customer dashboard and the invoice until the admin marks it paid. Fees are settled outside the app and are not charged through Razorpay.
- **Damage penalties:** an administrator can record a separate damage charge and description on return. Late and damage penalties can coexist and are settled manually.
- **Cancellation and refunds:** eligible pending orders restore reserved stock when cancelled. Paid Razorpay orders require refunds to be enabled; the refund is tracked separately from the rental status. Unpaid cash-on-delivery cancellations do not require a gateway refund.
- The allowed moves live in one place (`RentalService`), so accept, cancel and return cannot skip a step.

## Technology

- Java 17 and Spring Boot 3.2.1
- Spring MVC and Thymeleaf (server-rendered pages), Bootstrap 5
- Spring Data JPA and Hibernate, MySQL 8
- Spring Security with role-based access (`ADMIN`, `CUSTOMER`), JWT in an HTTP-only cookie, and CSRF protection
- Razorpay for online payments, with server-side amount checks and signature verification
- JUnit 5, Mockito and Spring MVC Test
- Maven, GitHub Actions
- Flyway for database schema migrations
- Docker and Docker Compose for containerization
- AWS EC2 and AWS RDS for cloud deployment
- Caddy and Let's Encrypt for reverse proxy and HTTPS
- JaCoCo for test coverage and Dependabot for dependency monitoring
- Spring Boot Mail, Gmail SMTP and Thymeleaf email templates.
- Transaction-aware email notifications using Spring Events.
- Spring scheduling for refund reconciliation and rental due-date reminders.

## Getting started

### Prerequisites

- JDK 17
- Maven 3.9 or newer
- MySQL 8 running locally

### 1. Create the database

The app expects a database named `springdb` (override with `DB_URL`) and connects as `root` (override with `DB_USERNAME`). Flyway creates the schema on first start for an empty database and manages subsequent versioned migrations.

```sql
CREATE DATABASE springdb;
```

### 2. Set environment variables

Secrets are read from the environment and are never committed.

| Variable                                  | Required | Purpose                                                                                   |
| ----------------------------------------- | -------- | ----------------------------------------------------------------------------------------- |
| `DB_PASSWORD`                             | yes      | Database password                                                                         |
| `JWT_SECRET`                              | yes      | Signing key for login tokens. At least 32 characters. The app refuses to start without it |
| `DB_URL`                                  | no       | JDBC URL (default `jdbc:mysql://localhost:3306/springdb`)                                 |
| `DB_USERNAME`                             | no       | Database user (default `root`)                                                            |
| `PORT`                                    | no       | HTTP port (default `8085`)                                                                |
| `SPRING_PROFILES_ACTIVE`                  | no       | `dev` (default) or `prod`, see below                                                      |
| `ADMIN_USERNAME`                          | no       | Username for the admin account created on startup                                         |
| `ADMIN_PASSWORD`                          | no       | Admin password, at least 8 characters. With no admin variables, no admin is created       |
| `ADMIN_EMAIL`                             | no       | Admin email (default `admin@furento.com`)                                                 |
| `RAZORPAY_KEY_ID`                         | no       | Razorpay key id. Without Razorpay keys only cash on delivery is offered                   |
| `RAZORPAY_KEY_SECRET`                     | no       | Razorpay key secret                                                                       |
| `JWT_COOKIE_SECURE`                       | no       | Mark the login cookie `Secure`. Default `false` in dev and `true` in prod                 |
| `DDL_AUTO`                                | no       | Prod only: Hibernate schema mode (default `validate`); Flyway manages DDL                 |
| `FURENTO_UPLOAD_DIR`                      | no       | Folder for uploaded product images (default `uploads/furniture`)                          |
| `SERVER_SERVLET_SESSION_COOKIE_SECURE`    | no       | Enable secure session cookies over HTTPS                                                  |
| `SERVER_SERVLET_SESSION_COOKIE_SAME_SITE` | no       | Session cookie SameSite policy (Lax in AWS deployment)                                    |
| `TRUST_FORWARDED_FOR`                     | no       | Trust forwarded client IPs only behind a controlled reverse proxy (default `false`)       |
| `MAIL_ENABLED`                            | no       | Enable email notifications (default `false`)                                              |
| `MAIL_USERNAME`                           | no       | Gmail SMTP account                                                                        |
| `MAIL_PASSWORD`                           | no       | Gmail app password (required when email is enabled)                                       |
| `REFUNDS_ENABLED`                         | no       | Enable automated Razorpay refunds (default `false`); use test keys for this demo          |
| `REMINDERS_ENABLED`                       | no       | Enable scheduled rental reminders (default `false`); requires email to be configured      |
| `REMINDER_CRON`                           | no       | Reminder schedule (default `0 0 9 * * *`, 9 AM Asia/Kolkata)                              |

### 3. Run

PowerShell:

```powershell
cd furniture-rental-system
$env:DB_PASSWORD    = "your-mysql-password"
$env:JWT_SECRET     = [Convert]::ToBase64String((1..48 | ForEach-Object { Get-Random -Maximum 256 }))
$env:ADMIN_USERNAME = "admin"
$env:ADMIN_PASSWORD = "choose-a-strong-password"
mvn spring-boot:run
```

Bash:

```bash
cd furniture-rental-system
export DB_PASSWORD='your-mysql-password'
export JWT_SECRET="$(openssl rand -base64 48)"
export ADMIN_USERNAME=admin
export ADMIN_PASSWORD='choose-a-strong-password'
mvn spring-boot:run
```

On Windows you can instead copy `furniture-rental-system/run-local.example.ps1` to `run-local.ps1` (which is git-ignored), fill in your values, and start the app with `.\run-local.ps1`. The script keeps the same `JWT_SECRET` between runs for you.

Open <http://localhost:8085>. On first start the app seeds the categories and a sample furniture catalog. Reuse the same `JWT_SECRET` between runs, otherwise existing logins stop working.

Registered users are always customers. The admin account comes only from the `ADMIN_*` variables.

### Optional email notifications and reminders

Set `MAIL_ENABLED=true`, `MAIL_USERNAME` and `MAIL_PASSWORD` in the environment (use a Gmail app password). Never commit credentials. SMTP uses authenticated STARTTLS. Check spam if a test email does not appear in the inbox.

Set `REMINDERS_ENABLED=true` to send reminders for active rentals 1–3 days before the due date, on the due date and when overdue. The default schedule runs daily at 9 AM IST. Reminder stages and due dates are tracked to avoid routine duplicate notifications.

## Run with Docker

This starts the app and a MySQL database together, with no Java or MySQL installed on your machine.

1. Install Docker Desktop.
2. Copy `.env.example` to `.env` and fill in the values (at least `DB_PASSWORD` and `JWT_SECRET`).
3. From the repo root, run:
   ```bash
   docker compose up --build
   ```
4. Open <http://localhost:8085>. The first start applies Flyway migrations and seeds the sample catalog.

Useful commands:

| Command                      | What it does                                          |
| ---------------------------- | ----------------------------------------------------- |
| `docker compose logs -f app` | Follow the app logs                                   |
| `docker compose ps`          | Show whether both containers are healthy              |
| `docker compose down`        | Stop everything and keep the data                     |
| `docker compose down -v`     | Stop and also delete the database and uploaded images |

The compose file runs the `prod` profile with `JWT_COOKIE_SECURE=false` so login works over plain http. Set it to `true` in `.env` when you serve the site over HTTPS. Stop any copy of the app already running on port 8085 first.

## Profiles and health check

- **`dev`** (default): SQL logging on, template cache off, verbose app logs.
- **`prod`** (`SPRING_PROFILES_ACTIVE=prod`): no SQL logging, template cache on, login cookie marked `Secure`, proxy headers honoured, and error pages that never show internals. Over plain http, set `JWT_COOKIE_SECURE=false` or login will not stick.
- `GET /actuator/health` reports whether the app and its database are up. It needs no login and is meant for Docker and hosting health checks.

## Cloud Deployment

FURENTO is deployed on AWS using Docker, Amazon EC2, and Amazon RDS, with HTTPS enabled through Caddy and Let's Encrypt.

### Infrastructure

- AWS EC2 (Amazon Linux 2023, t3.micro)
- AWS RDS MySQL 8.4
- Docker and Docker Compose
- Caddy reverse proxy
- Let's Encrypt HTTPS with automatic certificate renewal
- Flyway database migrations
- Persistent Docker volume for furniture images

### Architecture

```mermaid
flowchart TD
    A[Client Browser] -->|HTTPS| B[Caddy Reverse Proxy]
    subgraph EC2[AWS EC2]
        B --> C[Spring Boot Application]
        C --> D[Persistent Image Storage]
    end
    C -->|TLS| E[AWS RDS MySQL]
```

### Production Security

- Automatic HTTP-to-HTTPS redirection
- HSTS, clickjacking and MIME-sniffing protection
- Secure, HttpOnly JWT and session cookies
- SameSite cookie protection
- CSRF protection
- Login rate limiting and IP-based access restrictions
- Restricted SSH access
- Private database connectivity with TLS verification
- Environment-based secret configuration

### Database migrations, backup and recovery

- The private RDS MySQL 8.4 database uses Flyway versioned migrations. Schema version 3 was applied and validated successfully, including refund tracking and rental reminder tracking.
- A logical database backup was exported using `mysqldump` over a verified TLS connection, protected with owner-only permissions, and a SHA-256 checksum was generated.
- The backup was restored into an isolated MySQL database; schema and representative user, rental and payment record counts were checked successfully.
- Keep database backups and credentials outside source control. Test restoration before relying on a backup.

### Live Demo

Successfully deployed and functionally tested on AWS on 5 December 2026. Latest live verification: 9 December 2026.

The live demonstration is available upon request.
Access is intentionally restricted to authorized IP addresses.
Razorpay operates in test mode only.

## Razorpay test mode

Online payments use Razorpay. Generate test keys in the Razorpay dashboard (see their docs), then set `RAZORPAY_KEY_ID` and `RAZORPAY_KEY_SECRET`. Without keys, only cash on delivery is offered.

For test payments, use UPI `success@razorpay` to simulate success or `failure@razorpay` to simulate a failure.

### Refunds

Set `REFUNDS_ENABLED=true` alongside Razorpay test credentials to enable full refunds for eligible cancelled paid orders. Refund requests use an idempotency key, store the gateway refund ID and track `REFUND_PENDING`, `REFUNDED` and `REFUND_FAILED` states. Pending refunds are reconciled with Razorpay periodically. No real money is processed in the portfolio demo.

## Tests and CI

```bash
cd furniture-rental-system
mvn clean verify
```

The standard test suite uses mocks and test configuration. It covers the cart, pricing and tax, the rental lifecycle, late and damage penalties, payment and refund logic, email notifications, rental reminders, JWT handling and API security. The optional live email smoke test requires separate mail configuration.

Latest recorded local test run (December 2026):

| Metric         | Result |
| -------------- | ------ |
| Tests reported | 184    |
| Passed         | 183    |
| Failures       | 0      |
| Errors         | 0      |
| Skipped        | 1      |

JaCoCo generates the coverage report at `furniture-rental-system/target/site/jacoco/index.html`.

GitHub Actions runs the same build on every push and pull request (`.github/workflows/ci.yml`).

## Project structure

```
furniture-rental-system/
  pom.xml
  src/main/java/com/furniture/rental/
    config/       security, upload and model configuration
    controller/   web and API endpoints
    dto/          cart and cart item
    entity/       JPA entities (rental, furniture, payment, delivery, ...)
    loader/       data and admin seeders
    repository/   Spring Data repositories
    security/     JWT service, filter and password encoder
    service/      rental, furniture, payment and user logic
    util/         pricing and tax rules
  src/main/resources/
    db/migration/  Flyway SQL migrations
    templates/    Thymeleaf pages (customer, admin, invoice, emails)
    static/css/   styles
    furniture-catalog.json   sample catalog
  src/test/java/  unit and web-layer tests
```

## Known Limitations

- **Spring Boot version:** Spring Boot 3.2.1 is retained for compatibility. Upgrading to a supported version is a future enhancement. This deployment is a restricted portfolio demonstration, not a production service for real customers.
- **Database compatibility:** Flyway 10.15.0 emits a compatibility warning for MySQL 8.4, although the deployed migrations have validated and completed successfully.
- **Payments:** Razorpay is in test mode only. Automated full refunds apply to eligible paid orders cancelled before delivery; partial refunds and real-money processing are outside the demo scope.
- **Penalties:** Late and damage fees are settled manually, not through online payment.
- **Rental returns:** Returns are per order rather than per individual item; for mixed rental durations the latest end date is used.
- **Email:** Delivery depends on SMTP and recipient spam filtering. Reminder tracking reduces duplicates but does not guarantee exactly-once email delivery.
- **Image storage:** Furniture images are stored on the EC2 instance disk using a persistent Docker volume. Amazon S3 integration is a planned future improvement.
- **Rate-limiting counters:** Stored in memory; reset on application restart and do not work across multiple servers.

## Roadmap

Optional future enhancements:

- GST-compliant invoices with per-item rates
- Amazon S3 image storage
- Per-item returns for orders with mixed rental durations
- Distributed login rate limiting for multi-instance deployments

## License

Portfolio project. All rights reserved.
