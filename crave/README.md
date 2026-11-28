# Crave — Restaurant Management & Ordering System

COMP 3520 Software Engineering · Group 9 (Brahm Singh Bhasin, Akashdeep Singh, Alika Kaur Sandhu, Hasan Mifta)

Crave is a single-restaurant web app, designed mobile-first. It connects **customers, service staff, kitchen staff, delivery riders and managers** through one shared, always up-to-date record of orders, tables, reservations, inventory and deliveries. It is built to the design in Assignment 1:

| Layer | Technology |
|---|---|
| Client | HTML5, CSS3, JavaScript (responsive single-page app, no framework) |
| Application | Java 17 + Spring Boot 3 (Web, Security, Data JPA, Validation, Actuator) |
| Database | MySQL 8 (`mysql` profile). An embedded H2 file database in MySQL mode is the zero-setup default. |
| Build / test | Maven, JUnit 5, Spring Test / MockMvc, GitHub Actions CI |

---

## 1. Run it (about 2 minutes)

**Requirements:** JDK 17 or newer and Maven 3.9+. IntelliJ IDEA already includes Maven.

```bash
cd crave
mvn spring-boot:run
```

Open **http://localhost:8080**. The first start creates the database in `./data/` and loads the demo data: accounts, the menu, inventory, live orders and 30 days of history. Delete the `data/` folder to reset everything.

*IntelliJ:* File → Open → choose the `crave` folder (the one containing `pom.xml`), wait for Maven to import, then run `CraveApplication`.

### Run on MySQL (the production database)

```bash
docker compose up -d                                   # starts MySQL 8 on port 3306
mvn spring-boot:run -Dspring-boot.run.profiles=mysql   # creates the tables and seeds demo data
```

If you use a local MySQL instead of Docker, set `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER` and `DB_PASSWORD`. The defaults are `localhost:3306/crave`, user `crave`, password `crave`.

### Build a runnable jar

```bash
mvn clean package
java -jar target/crave-1.0.0.jar        # add --spring.profiles.active=mysql for MySQL
```

---

## 2. Demo accounts

The login page lists these accounts. Tap one to fill it in.

| Role | Email | Password | Notes |
|---|---|---|---|
| Customer | emma@crave.test | Customer@123 | has an active delivery, order history and a booking |
| Customer | liam@crave.test | Customer@123 | has an order waiting to be confirmed and an open support ticket |
| Service staff | sam@crave.test | Staff@123 | staff PIN **1234** |
| Kitchen | kai@crave.test | Staff@123 | PIN 1234 |
| Rider | riya@crave.test | Staff@123 | already clocked in |
| Rider | rob@crave.test | Staff@123 | not clocked in, so he can't be assigned deliveries |
| Manager | maya@crave.test | Manager@123 | asks for a 6-digit code, which the prototype shows on screen |

**Simulated payments:** card `4242 4242 4242 4242` is approved. Card `4000 0000 0000 0002` is always declined. Use any future expiry date (e.g. 12/30) and any CVC.
**Promo codes:** `WELCOME10` (10% off), `CRAVE5` ($5 off orders over $30), `SUMMER20` (expired, to show the error message).

---

## 3. Suggested presentation script (about 12 minutes)

Use two browser windows side by side. One can be a private window, so each window keeps its own session.

1. **Guest → customer.** As a guest, browse the menu: *Grilled Salmon* shows **Sold out** because salmon stock is 0, and *Pumpkin Soup* is disabled. Register a new account; the validation messages show (passwords do not match, the email already exists).
2. **Order.** As Emma, open *Classic Smash Burger*. You must pick a side, and you can add extras, set a quantity of 1–20 and write a note of up to 200 characters; the price updates live. In the cart, switch between Pickup, Dine-in and Delivery and watch fees and tax recalculate. Try `SUMMER20` (expired), then `WELCOME10`.
3. **Checkout failure, then success.** Pay with the decline card: no order is created and the cart is kept. Pay with 4242…: you land on live tracking, which refreshes every 5 s.
4. **Service staff (Sam), second window.** The new order appears under **Orders**. Press *Confirm*. Note the notification bell.
5. **Kitchen (Kai).** The ticket appears under *New*, with notes and allergens. Press *Start preparing*, then *Mark ready*. Emma's tracker moves forward by itself.
6. **Delivery.** As Sam, open **Delivery** and assign the order to Riya. Rob is greyed out because he is off shift. As Riya, choose *Picked up*, then *Mark delivered*. Emma can now leave a review and reorder.
7. **Reservations.** As Emma, book a table: date strip, guests 1–12, half-hour slots, and full times are struck through. If a slot fills up while you are booking, you are offered the nearest free times. As Sam, open **Tables** to seat a walk-in, then **Bookings** to seat a reservation.
8. **Manager (Maya).** Sign in with the on-screen 6-digit code. If you enter a wrong code 3 times, the code expires. Then show:
   * **Dashboard:** net sales, orders, average order value, reservations, low stock and alerts.
   * **Sales report:** export a CSV and print.
   * **Analytics:** prep time, table turnover, repeat customers, ratings and demand by hour and weekday.
   * **Approvals:** approve Sam's refund and Kai's waste adjustment.
   * **Inventory:** stock receipts and the ledger.
   * **Menu:** edit a price. Old orders keep their old price.
   * **Settings:** every change is logged with the manager's name and time.
   * **Employees:** try to deactivate Maya. It's blocked because she is the last active manager.
9. **Security.** Signed in as a customer, open `/#/manager`. The page is refused, and the server also returns 403.

---

## 4. Requirements traceability (Assignment 1 → implementation)

| Requirement | Where it is implemented |
|---|---|
| C-FR1 Registration & authentication | `user/AuthService`, `AuthController`; BCrypt; lockout after 5 failed sign-ins |
| C-FR2 Customer dashboard | `views/customer.js#home`: active order, cart count, popular items, shortcuts, empty states |
| C-FR3 Menu browsing | `menu/MenuService#browse`: search by name or description, category filter, pagination; sold out / unavailable items are marked |
| C-FR4 Customisation | required and optional option groups, quantity 1–20, notes ≤ 200, server-side price (`cart/PricingService`) |
| C-FR5 Cart | `cart/CartService`: add/change/remove, fulfilment type, promo codes, totals recalculated on every change |
| C-FR6 Checkout | `order/OrderService#checkout`: idempotency key plus cart row lock, so one order per submission; a failed payment rolls back (no order, stock holds released, cart kept) |
| C-FR7 Order tracking | status and history; 5 s refresh that stops at a final status; ETA only when known; another customer's order shows "unavailable" |
| C-FR8 Reservations | `reservation/ReservationService`: 1–12 guests, 30 days ahead, half-hour slots, 90-minute window, pessimistic table locks so bookings never overlap, alternative times, reference number |
| C-FR9 History & reorder | paginated history and receipts; reorder at current prices, reporting unavailable items and price changes |
| C-FR10 Profile | edit details; password change verifies the current password and signs out other sessions (`SessionService`) |
| M-FR1 Manager 2-step login | `OtpChallenge`: hashed 6-digit code, 3-minute expiry, burned after 3 wrong attempts |
| M-FR2 Manager dashboard | `report/ReportService#dashboard`: period selector, % change against the previous period, alerts, stale-data notice |
| M-FR3 Sales reports | sales, discounts, refunds, tax and delivery fees by day, fulfilment, payment and item; CSV export and print |
| M-FR4 Inventory | `inventory/InventoryService`: receipts, holds, usage, approved adjustments; a guard flag deducts stock only once |
| M-FR5 Menu management | add, edit, enable, disable, archive; option groups, recipes, prices; orders store snapshots |
| M-FR6 Analytics | prep time, table turnover, repeat-customer rate, ratings, demand by hour and weekday |
| M-FR7 Settings | `settings/SettingsService`: per-field change history with name and time; hour changes that clash with bookings are rejected |
| Common FR1 Notifications | `notification/NotificationService`: role-targeted; a unique (recipient, event) key blocks duplicates |
| Common FR2 Reviews | one per completed order, 1–5 stars, manager replies only |
| Common FR3 Help & support | searchable FAQ; tickets with `SUP-######` tracking numbers; customers see only their own tickets; manager queue |
| Staff dashboard | clock in/out with hashed PIN (duplicate clock-ins and orphan clock-outs are rejected), shifts, counts per role |
| Kitchen | queue sorted by urgency, then by confirmation time; only Confirmed → Preparing → Ready; staff name and time recorded; no payment or contact data |
| Delivery | Ready-only assignment; rider must be active, clocked in and under the delivery limit; riders see only their own orders; failed deliveries alert service staff |
| Roles / NFR 7 | `config/SecurityConfig` URL rules, `@PreAuthorize` and ownership checks in services; JSON errors with no internal detail |
| NFR 2 Update speed | every live board polls every 5 s; offline / stale banners keep the last good data visible with a Retry button |
| NFR 3 Integrity | idempotency keys (orders, bookings), pessimistic locks (stock, tables, carts), optimistic `@Version` (orders, tables) |
| NFR 4 Reliability | data persisted in the database; `scripts/backup-mysql.sh` / `restore-mysql.sh` |
| NFR 6 Responsive | bottom tab bar on phones, sidebar on desktop; tested at 390 px and 1366 px |
| NFR 8 Credentials | BCrypt for passwords and PINs; only card last-4 stored; HttpOnly SameSite cookies; CSRF protection; Content-Security-Policy |
| NFR 9 Accessibility | labelled controls, visible focus ring, skip link, keyboard-operable, ≥ 4.5:1 contrast, statuses always shown as text (not colour only) |
| NFR 10 Maintainability | one package per functional area; CI on every push (`.github/workflows/ci.yml`) |
| NFR 11 Scalability | paginated menu, orders, reviews and audit log |
| NFR 12 Availability | `/actuator/health`; the app shows "offline or unavailable" instead of stale data |

---

## 5. Project structure

```
src/main/java/ca/tru/crave
├── user/          accounts, sign-in, manager OTP, sessions, profile
├── menu/          categories, items, option groups, recipes
├── cart/          cart, pricing, promotions
├── order/         checkout, order life cycle, payments, kitchen/rider/service endpoints
├── reservation/   tables, bookings, walk-ins, table sessions
├── inventory/     ingredients, stock ledger
├── staff/         shifts, attendance, employee administration
├── approval/      refund and stock-adjustment approvals
├── review/  support/  notification/  settings/  report/  audit/
├── config/        security, demo-data seeder
└── common/        errors, money, paging, clock
src/main/resources/static   index.html, css/app.css, js/ (api, ui, app, views/*)
src/test/java               unit tests and Spring Boot integration tests
```

## 6. Tests

```bash
mvn test
```

* `PricingServiceTest`: taxes, delivery fee, percent and fixed promos, expiry, quantity and note limits.
* `OrderRulesTest`: allowed status transitions; the simulated card processor (Luhn check, decline, expiry).
* `CraveIntegrationTest`, against the full app with in-memory H2 and seeded data:
  * customer sign-in, generic error on a wrong password
  * role boundaries return 401 or 403, and another customer's order returns 404
  * manager OTP, including three wrong codes
  * registration validation, and a password change signing out other sessions
  * idempotent checkout, and a declined payment rolling back
  * stock deducted only once, and kitchen transition rules
  * **two simultaneous bookings for the only 12-seat table: exactly one succeeds**
  * the last manager can't be deactivated, and the health check works

GitHub Actions runs the full test suite on every push, then starts the jar against a real MySQL 8 service and checks `/actuator/health`.

## 7. Backups

```bash
scripts/backup-mysql.sh                       # daily via cron; keeps the last 14 backups
scripts/restore-mysql.sh backups/crave-….sql.gz
```

## 8. Prototype simplifications (as stated in Assignment 1)

* Payments are simulated (`SimulatedPaymentGateway`). No real card data is stored.
* The manager's verification code is shown on screen instead of being emailed. Set `crave.demo.show-otp=false` to hide it.
* There is no live map tracking; delivery progress is shown by status.
* Behind HTTPS in deployment, set `COOKIE_SECURE=true`.
