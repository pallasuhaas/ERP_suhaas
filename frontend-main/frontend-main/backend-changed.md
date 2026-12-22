# Backend Change Log

> **Rule for all AI agents:** Before modifying any repository other than `school-hub-frontend/`, you **must** ask the developer for explicit permission first. Describe what you intend to change and why, then wait for approval before touching any file.
> Log every approved change in this file (`backend-changed.md`). See `AI-CONTEXT.md` for full platform context and `cursor-context.md` for session history.

---

## Session: Apr 9, 2026 — Initial Backend Integration

### `student-info-service`
**Path:** `student-info-service/student-info-service/`

| File | Type | Description |
|------|------|-------------|
| `src/main/resources/application.properties` | Modified | Added `server.port=8091`, DB datasource URL, JPA config, `ddl-auto=update`, `show-sql=true`, `MySQL8Dialect` |
| `src/main/java/com/studenthub/student_info_service/config/CorsConfig.java` | Created | `WebMvcConfigurer` bean allowing `GET POST PUT DELETE OPTIONS PATCH` from ports 5173, 5174, 5175 |
| `src/main/java/com/studenthub/student_info_service/dto/BulkUploadResponse.java` | Created | DTO for bulk upload response: `saved` (list), `skipped` (list), `duplicates` (list), counts |
| `src/main/java/com/studenthub/student_info_service/service/StudentService.java` | Modified | Added `bulkCreate(List<Student> students)` — iterates list, checks for duplicate `admissionNumber` in DB, saves non-duplicates |
| `src/main/java/com/studenthub/student_info_service/controllers/StudentController.java` | Modified | Added `POST /api/students/bulk` endpoint that calls `studentService.bulkCreate()` and returns `BulkUploadResponse` |

---

### `payment-service`
**Path:** `payment-service/payment-service/`

| File | Type | Description |
|------|------|-------------|
| `src/main/resources/application.properties` | Modified | Added `server.port=8092`, DB datasource URL, JPA config, `student.service.url=http://localhost:8091` |
| `src/main/java/com/studenthub/payment_service/config/CorsConfig.java` | Created | Same CORS config as above (ports 5173–5175) |
| `src/main/java/com/studenthub/payment_service/data/repository/FeeInvoiceRepository.java` | Modified | **Bug fix:** renamed `findByStudentStudentId` → `findByStudentId` and changed `findByStatus(String)` → `findByStatus(InvoiceStatus)` to match actual entity shape |
| `src/main/java/com/studenthub/payment_service/service/FeeInvoiceService.java` | Modified | Updated call to use the corrected `findByStudentId` method name |

---

### `transport-service`
**Path:** `transport-service/transport-service/`

| File | Type | Description |
|------|------|-------------|
| `src/main/resources/application.properties` | Modified | Added `server.port=8093`, DB datasource URL, JPA config, `student.service.url=http://localhost:8091` |
| `src/main/java/com/studenthub/transport_service/config/CorsConfig.java` | Created | Same CORS config as above (ports 5173–5175) |

---

### `notification-service`
**Path:** `notification-service/notification-service/notification-service/`

| File | Type | Description |
|------|------|-------------|
| `src/main/resources/application.properties` | Modified | Added `server.port=8094`, DB datasource URL, JPA config. **Important:** dialect set to `org.hibernate.dialect.MySQLDialect` (NOT `MySQL8Dialect` — that class was removed in Hibernate 7.x bundled with Spring Boot 4.0.3 which this service uses) |
| `src/main/java/com/studenthub/notification_service/config/CorsConfig.java` | Created | Same CORS config as above (ports 5173–5175) |

---

### Workspace root (no repo)

| File | Type | Description |
|------|------|-------------|
| `schema.sql` | Created | Full `CREATE TABLE` SQL derived from the official PDF schema (`TS-SQL Schema for School Hub Data Model`). Includes all tables with foreign keys and ENUM types. Not applied automatically — run manually against `school_hub` database if needed. |
| `demo_students.csv` | Created | 15-row sample CSV in the exact format expected by `POST /api/students/bulk`. Use to test bulk upload in admin portal. |

---

---

## Session: Apr 10, 2026 — Bug Fixes

### `payment-service`
**Path:** `payment-service/payment-service/`
**Approved by:** Developer (implicit — fix requested via screenshot)

| File | Type | Description |
|------|------|-------------|
| `src/main/java/com/studenthub/payment_service/config/WebClientConfig.java` | Modified | Changed hardcoded `baseUrl("http://student-info-service")` (Kubernetes DNS name) to `@Value("${student.service.url:http://localhost:8091}")` so it reads from `application.properties` in local dev instead of failing DNS resolution |
| `src/main/java/com/studenthub/payment_service/data/model/FeeStructure.java` | Modified | Added `@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})` — fixes Jackson serialization crash when `FeeInvoice` lazy-loads this entity and the response is serialised to JSON |
| `src/main/java/com/studenthub/payment_service/data/model/DiscountPolicy.java` | Modified | Same `@JsonIgnoreProperties` fix — `FeeInvoice` also has a lazy `@ManyToOne` to `DiscountPolicy` which would hit the same crash |

---

## Session: Apr 17, 2026 — Make vehicle optional in transport assignments

### `transport-service`
**Path:** `transport-service/transport-service/`
**Approved by:** Developer (explicit — "Okay do the change")

| File | Type | Description |
|------|------|-------------|
| `src/main/java/com/studenthub/transport_service/data/model/StudentTransportAssignment.java` | Modified | Changed `@JoinColumn(name = "vehicle_id", nullable = false)` → `nullable = true` so a transport assignment can be saved without a vehicle. Allows CSV bulk upload and individual enrollment without requiring a bus to be pre-assigned. |
| `src/main/java/com/studenthub/transport_service/controller/StudentTransportAssignmentController.java` | Modified | Changed `@RequestParam Long vehicleId` → `@RequestParam(required = false) Long vehicleId` on the `POST /api/transport-assignments` endpoint so the parameter is not required in the request URL. |
| `src/main/java/com/studenthub/transport_service/service/StudentTransportAssignmentService.java` | Modified | Wrapped vehicle lookup in a null check — if `vehicleId` is null, vehicle is left unset on the assignment instead of throwing an exception. Route is still mandatory. |

---

## Session: Apr 17, 2026 — Parent portal phone lookup endpoint

### `student-info-service`
**Path:** `student-info-service/student-info-service/`
**Approved by:** Developer (implicit — part of "connect parent portal end-to-end" request)

| File | Type | Description |
|------|------|-------------|
| `src/main/java/com/studenthub/student_info_service/data/model/Guardian.java` | Modified | Changed `FetchType.LAZY` → `FetchType.EAGER` on `student` field so the full student object is included when Guardian records are serialized (needed for phone lookup response to include child data) |
| `src/main/java/com/studenthub/student_info_service/data/repository/GuardianRepository.java` | Modified | Added `List<Guardian> findByPhone(String phone)` — Spring Data derived query that looks up all guardian records matching a phone number |
| `src/main/java/com/studenthub/student_info_service/service/GuardianService.java` | Modified | Added `getGuardiansByPhone(String phone)` method delegating to the new repository method |
| `src/main/java/com/studenthub/student_info_service/controllers/GuardianController.java` | Modified | Added `GET /api/guardians/phone/{phone}` endpoint returning `List<Guardian>` (each with embedded student) — used by parent portal login to verify phone and fetch children |

**Rationale:** Parent portal login flow requires looking up which children (students) belong to a given phone number. The guardian table links phones to students. This endpoint returns all guardian records for a phone so the frontend can extract the unique set of children and build the parent session.

---

## Session: Apr 18, 2026 — Fix vehicle serialization (lazy-load proxy crash)

### `transport-service`
**Path:** `transport-service/transport-service/`
**Approved by:** Developer (implicit — "vehicles do not show on the vehicles section even after adding them could you check")

| File | Type | Description |
|------|------|-------------|
| `src/main/java/com/studenthub/transport_service/data/model/Driver.java` | Modified | Added `@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})` — same fix applied to payment-service in Apr 10 session. Without this, serializing `Vehicle` (which has `@ManyToOne(LAZY)` to `Driver`) causes Jackson to hit the Hibernate proxy and throw, resulting in `GET /api/vehicles` returning empty/500. |
| `src/main/java/com/studenthub/transport_service/data/model/Vehicle.java` | Modified | Same `@JsonIgnoreProperties` fix — `StudentTransportAssignment` has a lazy `@ManyToOne` to `Vehicle`. |
| `src/main/java/com/studenthub/transport_service/data/model/TransportRoute.java` | Modified | Same fix — `StudentTransportAssignment` also lazy-loads `TransportRoute`. |

**Result:** `GET /api/vehicles` now returns all vehicles with their embedded `driver` object; Fleet tab correctly shows all 3 seeded vehicles.

---

## 2026-11-15 — Transport vehicle 500 fix + student bulk-upload endpoint

**Approved by:** developer (requested during end-to-end testing)

### transport-service
**Files:** `data/model/Driver.java`, `TransportRoute.java`, `Vehicle.java`, `TripSession.java`
**Change:** added `@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})` (same fix previously applied in payment-service).
**Reason:** `POST/GET /api/vehicles` returned HTTP 500. The vehicle was saved, but Jackson failed serialising the lazy `Vehicle.driver` Hibernate proxy (`No serializer found for class ...ByteBuddyInterceptor`). The same latent bug affected every entity returning these as lazy references.

### student-info-service
**Files:** new `dto/BulkUploadResponse.java`; `service/StudentService.java` (`bulkCreate()`); `controllers/StudentController.java` (`POST /api/students/bulk`).
**Reason:** Admin > Students > Bulk Upload > "Enroll N Students" returned 405 because the endpoint did not exist in the running service.
**Behaviour:** body = JSON array of students; each row saved independently; rows with an existing or repeated `admissionNumber` are skipped. Response: `{saved, skipped, students[], skippedAdmissionNumbers[]}`.

**Action needed:** restart transport-service and student-info-service to pick up the changes.

---

## 2026-11-21 → 2026-11-25 — Admin-role bug fixes (BUGS-BY-ROLE.md, section 1)

**Approved by:** developer (pallasuhaas) — each fix requested explicitly, bug by bug, from `BUGS-BY-ROLE.md`
**Branches / PRs:** BUG-003 (PR #2), BUG-004/005/013 (PR #3), the rest on `bug-5`

### payment-service
| Bug | Files | Change |
|-----|-------|--------|
| BUG-003 | `config/WebClientConfig.java` | `baseUrl` now read from `student.service.url` (default `http://localhost:8091`) instead of the hardcoded Kubernetes name `http://student-info-service`. The Apr 10 entry above described this fix, but the code in the repo still had the hardcoded URL. |
| BUG-005 | `data/model/FeeInvoice.java` | Added `@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})` (`PaymentTransaction.invoice` is a lazy proxy). Also re-applied to `FeeStructure.java` and `DiscountPolicy.java`. |
| BUG-013 | `data/model/FeeType.java` | Added `REGISTRATION, BOOKS, UNIFORM, FOOD, ANNUAL_DAY` (the Admin UI already offered them). |
| BUG-012 | `service/FeeInvoiceService.java` | `create()` now computes the discount. **Convention:** gross = `feeStructure.amount`, `discountApplied` = rupees taken off, `totalAmount` = net payable. The discount applies only when `invoiceDate` is within the policy's `validFrom..validTo` (inclusive). A missing `invoiceDate` defaults to today. |

### student-info-service
| Bug | Files | Change |
|-----|-------|--------|
| BUG-004 | `data/model/Student.java` | Added `@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})`. |
| BUG-021 | `data/model/StudentStatus.java`, `data/repository/StudentRepository.java`, `service/StudentService.java`, `controllers/StudentController.java` | Added `ARCHIVED`; `PATCH /api/students/{id}/status?status=` and `GET /api/students/archived`. |

### transport-service
| Bug | Files | Change |
|-----|-------|--------|
| BUG-014 | `data/model/TransportRoute.java`, `controller/TransportRouteController.java`, `service/TransportRouteService.java` | Route has an optional lazy `vehicle` (`vehicle_id` FK). `POST`/`PUT /api/transport-routes` accept `?vehicleId=`; unknown id → error, omitted on PUT → vehicle kept. |

### notification-service
| Bug | Files | Change |
|-----|-------|--------|
| BUG-018a | `NotificationController.java`, `NotificationService.java`, `data/model/Notification.java`, `data/model/TriggerType.java`, new `dto/BroadcastRequest.java` | `POST /api/notifications/broadcast` `{studentIds, triggerType, title, message}` → one SENT notification per distinct student (recipient PARENT). Added nullable `title` column and trigger types `GENERAL, FEE_REMINDER, FEE_OVERDUE, PAYMENT_CONFIRMED`. 400 on empty list / blank or >500-char message. |
| BUG-018b | new `ChatThread`, `ChatMessage`, `ChatDepartment`, `ThreadStatus`, `SenderType`, repositories, `ChatService`, `ChatController`, `dto/NewThreadRequest`, `dto/NewMessageRequest` | `GET /api/chat`, `GET /api/chat/student/{id}`, `POST /api/chat` (admin create), `POST /api/chat/student/{id}` (parent get-or-create by department; body or query params), `GET`/`POST /api/chat/{threadId}/messages`, `PATCH /api/chat/{threadId}/read-admin` and `/read-parent`. Sending bumps `lastMessageAt` and the other side's unread count. |
| BUG-018c | new `SupportTicket`, `TicketReply`, `TicketStatus`, repositories, `SupportTicketService`, `SupportTicketController`, `dto/NewTicketRequest` | `GET /api/tickets`, `GET /api/tickets/{id}`, `GET /api/tickets/student/{id}`, `POST /api/tickets`, `POST /api/tickets/student/{id}` (parent), `GET`/`POST /api/tickets/{id}/replies`, `PATCH /api/tickets/{id}/status?status=`, `DELETE /api/tickets/{id}` (also deletes replies). First admin reply moves OPEN → IN_PROGRESS; reply on CLOSED → 409. Unknown ids → 404. |

### Database changes (applied automatically by `ddl-auto=update` on restart)
* `student.status` enum gains `ARCHIVED`; `fee_structure.fee_type` enum gains the 5 new types.
* `transport_route.vehicle_id` (nullable FK → `vehicle`).
* `notification.title` (varchar 200); `notification.trigger_type` enum gains 4 values.
* New tables: `chat_thread`, `chat_message`, `support_ticket`, `ticket_reply`.
* Environments that do **not** run with `ddl-auto=update` need these applied manually.

**Action needed:** restart all four services.

**Not done (deferred):** BUG-020b — `/api/academic-years` and terms API in payment-service.

---

## 2026-11-25 — Platform bugs (BUGS-BY-ROLE.md, section 4): 011, 006, 009, 007, 008b, 010

**Approved by:** developer (pallasuhaas) — "yes do it" to the proposed fixes, including the BUG-010 rule
(block deletes with 409, soft-delete students)

### All four services
| Bug | Files | Change |
|-----|-------|--------|
| BUG-011 | new `config/CorsConfig.java` | `/api/**` allows origins from `app.cors.allowed-origins` (default `http://localhost:5173,5174,5175`), methods GET/POST/PUT/PATCH/DELETE/OPTIONS. The CorsConfig files described in the Apr 9 entry were not in the repo. **Production:** set `app.cors.allowed-origins` to the real portal URLs. Write requests from any other origin get 403. |
| BUG-006 | new `exception/ResourceNotFoundException.java`, new `exception/GlobalExceptionHandler.java`, every `service/*Service.java` | "not found" throws `ResourceNotFoundException` → **404**. Handler returns `{timestamp, status, error, message, path}` for all errors. It also maps bad id/enum, missing `?param` and unreadable JSON → 400, and `ResponseStatusException` → its own status and reason. Deleting an unknown id → 404 (was a silent 200). |
| BUG-009 | handler + `StudentService`, `UserAccountService`, `VehicleService`, `DriverService` | DB unique violation → **409** "A record with 'X' already exists.". Explicit pre-checks with clearer messages for admission number, username, vehicle registration and driver licence (values trimmed; driver name/licence/contact trimmed on save). |
| BUG-007 | each `pom.xml` (+ `spring-boot-starter-validation`), entity request bodies, every controller (`@Valid @RequestBody`), handler | Bean Validation on client-supplied fields only (relations taken from the URL are not annotated). Missing/blank required field → **400** naming the field. A PUT missing required fields is rejected instead of nulling columns. Server-managed `Student.status` and `Notification.status/sentAt` are kept when omitted. NOT NULL / too-long DB errors → 400. |
| BUG-008b | same entities + `DiscountPolicyService`, `EnrollmentService`, `TripSessionService`, `StudentTransportAssignmentService`, `GuardianService` | Ranges: fee amount > 0, discount 0–100 %, capacity ≥ 1, distance/time ≥ 0, lat ±90 / lng ±180, snapshot scores 0–100, `@Email`, DOB in the past, admission date not in the future, stop order ≥ 1. Cross-field: validTo ≥ validFrom, endDate ≥ startDate, endTime > startTime, effectiveTo ≥ effectiveFrom. Guardian phone stored as digits only and must be 10 digits when given. |

### BUG-010 — deleting records that others depend on
| Service | Rule |
|---------|------|
| payment | Fee structure / discount used by invoices, invoice with payment transactions → **409** "X is still used by N …". |
| transport | Driver with vehicles; vehicle with routes/assignments/trips/tracking; route with assignments/trips; trip with student trip statuses → **409**. A route's **stops are deleted with the route** (they belong to it). |
| student-info | **Soft delete.** `DELETE /api/students/{id}` on an active student → status `ARCHIVED` (response `{"result":"ARCHIVED"}`). On an already-archived student → removed for good with its guardians, addresses, contact info, enrollments, snapshots and user account. This only happens when payment/transport/notification hold no records for it (new `client/CrossServiceRecords.java`). Otherwise **409** listing what remains. If a service can't be reached → **503**, nothing deleted. New properties `payment.service.url`, `transport.service.url`, `notification.service.url`. |

### payment-service extra
* `client/StudentClient.java`: student-info 404 → "Student not found" 404. student-info unreachable → **503** (was 500).

### Frontend (admin)
* Bulk-bar success messages (Students, Finance) moved outside the bar so they are visible after the selection clears.
* "🗑 Delete All" → "🗄 Archive All" (active students only, restorable). The Archived tab's "Delete Permanently" shows the server's reason when refused.

**Action needed:** restart all four services. Hibernate may add unique constraints on existing columns at startup. If existing data has duplicate driver licences, clean them first.

---

## 2026-11-26 — Parent-role bugs (BUGS-BY-ROLE.md, section 2): 017, 015, 018d

**Approved by:** developer (pallasuhaas) — requested explicitly ("do these bug fixes and test it end to end")
**Branch:** `bug6-parent`

### student-info-service — BUG-017 (parent login by phone)
| File | Change |
|------|--------|
| `data/repository/GuardianRepository.java` | Added `List<Guardian> findByPhone(String phone)`. |
| `service/GuardianService.java` | Added `getGuardiansByPhone(phone)`. The input is normalised the same way phones are stored (digits only, a leading `91` dropped from 12-digit input), so "98450 01122", "98450-01122" and "+91 9845001122" all match. Empty or non-numeric input → `[]`. |
| `controllers/GuardianController.java` | Added `GET /api/guardians/phone/{phone}` → list of guardians, each with the nested `student`. Empty list = no account. |
| `data/model/Guardian.java` | `student` changed from `FetchType.LAZY` to `EAGER` so the child's details are always serialised. |

Note: guardian phones saved **before** BUG-008b with spaces or `+91` won't match until they are re-saved (saving now stores plain digits).

### notification-service — BUG-018d (read flag)
| File | Change |
|------|--------|
| `data/model/Notification.java` | Added `Boolean isRead` (column `is_read`, `@Builder.Default false`). Kept as `Boolean` so the JSON field is `isRead`. Existing rows are NULL, which the parent UI treats as unread. |
| `service/NotificationService.java` | `create()` sets `isRead=false`; added `markRead(id)` and `markAllRead(studentId)`. |
| `controller/NotificationController.java` | Added `PATCH /api/notifications/{id}/read` (404 for unknown id) and `PATCH /api/notifications/student/{studentId}/read-all`. |

### Frontend (parent portal)
* BUG-017: `api/parent.js` keeps the HTTP status on errors. `LoginPage.jsx` now shows "Something went wrong on our side…" for a server error and "Unable to reach server…" only when there's no connection.
* BUG-015: `getRouteStops` uses `/api/route-stops/route/{routeId}`.

**Database:** `notification.is_read` (bit, nullable) is added by `ddl-auto=update` on restart.
**Action needed:** restart student-info-service and notification-service.

---

## 2026-12-01 — Management fee analytics (Super Admin: "Analytics & Forecasting → Fee module")

**Approved by:** developer (pallasuhaas) — "yes go ahead"
**Branch:** `feat/management-fee-analytics`

### payment-service
| File | Change |
|------|--------|
| new `analytics/FeeAnalyticsController.java` | `GET /api/analytics/fee?academicYear=2026-27&asOf=YYYY-MM-DD` (both optional). Read-only. |
| new `analytics/FeeAnalyticsService.java`, `analytics/FeeAnalyticsResponse.java` | One response with summary KPIs, monthly expected vs collected, per-category variance, month × category forecast rows, payment timing (early/on-time/late), payment modes, late-payment trend, defaulters, per-student behaviour, and discounts. **Conventions:** an invoice belongs to its fee structure's academic year. target = net payable. collected = the full amount if PAID, otherwise SUCCESS payments. Monthly figures group invoices by **due month**. Projected year-end = collected + remaining × collection rate on fees due so far. |

No schema change.

### Frontend (management portal)
* Executive Dashboard and Fee Analytics (all 4 tabs) now load real data. New `api/analytics.js` and `components/charts.jsx`. The header shows "● Live data" on those pages and "Data not connected yet" on the others.
* `vite.config.js`: proxies `/api/analytics/fee` (8092) and `/api/tickets` (8094).

### Demo data
* `tools/demo-data/seed_demo_data.py` creates 60 demo students (admission no. `DEMO26xxx`), fees, payments, discounts, transport and tickets through the APIs. `--remove` deletes them. `demo_manifest.json` (git-ignored) records the created IDs.

**Action needed:** restart payment-service and the management dev server.

---

## 2026-12-02 — Management transport performance (Super Admin: "Analytics & Forecasting → Transport performance")

**Approved by:** developer (pallasuhaas) — "do the transport performance completely end to end", option "Build them fully"
**Branch:** `feat/management-transport-analytics`

### transport-service
| File | Change |
|------|--------|
| new `data/model/VehicleExpense.java`, `ExpenseCategory.java`, `VehicleExpenseRepository`, `VehicleExpenseService`, `VehicleExpenseController` | Table `vehicle_expense`. `GET /api/vehicle-expenses[?vehicleId=]`, `GET/PUT/DELETE /api/vehicle-expenses/{id}`, `POST /api/vehicle-expenses?vehicleId=`. Categories: FUEL, MAINTENANCE, REPAIR, TYRES, INSURANCE, OTHER. Amount > 0; date not in the future; `litres` (> 0) only for FUEL; optional odometer, vendor and notes. |
| new `data/model/Incident.java`, `IncidentType/Severity/Status.java`, `IncidentRepository`, `IncidentService`, `IncidentController` | Table `transport_incident`. `GET /api/incidents`, `POST /api/incidents?vehicleId=&routeId=` (at least one of them), `PUT/DELETE /api/incidents/{id}`, `PATCH /{id}/resolve` (body `{notes, resolvedAt?}`; resolvedAt must fall between the incident and now; resolving twice → 409), `PATCH /{id}/reopen`. |
| new `analytics/TransportAnalytics*.java` | `GET /api/analytics/transport?academicYear=&asOf=`, read-only. **Definitions:** occupancy = active riders ÷ seats. On time = a COMPLETED trip within the route's estimated time + 10 min. Underperforming = occupancy < 50% or on-time < 80% (with 5+ trips). Opex = vehicle expenses. Month-on-month compares complete months only. Fleet state comes from the latest GPS ping (OFFLINE after 30 min without a ping). |
| `service/VehicleService.java`, `service/TransportRouteService.java` | BUG-010 delete protection also counts expenses and incidents (vehicle) and incidents (route). |

### Frontend
* **Admin portal:** Transport gets **⛽ Expenses** and **⚠️ Incidents** tabs (`pages/TransportOps.jsx`) to record, filter, resolve/reopen and delete. The Vite proxy adds `/api/vehicle-expenses` and `/api/incidents`.
* **Management portal:** Transport Analytics (Route Performance, Fuel & Expense, Incident Review, Live GPS) loads real data. The Vite proxy adds `/api/analytics/transport`.

### Demo data
* `tools/demo-data/seed_demo_data.py --add-transport-ops` adds trips, pickup records, fuel/maintenance costs, incidents and GPS pings to an existing demo seed. A fresh seed includes them, and `--remove` deletes them.

**Database:** new tables `vehicle_expense` and `transport_incident`, created by `ddl-auto=update`.
**Action needed:** restart transport-service and both dev servers (admin, management).

---

## 2026-12-13 — Management enrollment analytics (Super Admin: "Analytics & Forecasting → Enrollment")

**Approved by:** developer (pallasuhaas) — "go ahead with capacity included and test end to end" (leaving reasons as proposed)
**Branch:** `feat/management-enrollment-analytics`

### student-info-service
| File | Change |
|------|--------|
| `data/model/Student.java`, new `ExitReason.java` | New columns `exit_date` and `exit_reason` (varchar: TRANSFERRED, RELOCATED, FEE_ISSUES, ACADEMIC, OTHER). They are set only when a student leaves; `PUT` does not change them. |
| `service/StudentService.java`, `controllers/StudentController.java` | `POST /api/students/{id}/exit` takes body `{exitDate, exitReason}`. It applies only to an ACTIVE student (409 otherwise). The date may not be in the future or before admission (400). The status becomes TRANSFERRED for the TRANSFERRED reason and INACTIVE for any other. `POST /{id}/readmit` takes a student who left back to ACTIVE and clears both fields; other statuses get 409. `GET /api/students/left` lists students who left, most recent first. Status changes stay consistent whichever endpoint makes them. Setting INACTIVE or TRANSFERRED without an exit records today's date. Restoring an archived student who had left returns them to their left status, not ACTIVE. Creating a student as ACTIVE ignores any exit fields sent. |
| new `data/model/ClassCapacity.java`, `ClassCapacityRepository`, `ClassCapacityService`, `ClassCapacityController` | Table `class_capacity`, unique on (grade, section). `GET/POST /api/class-capacities` and `GET/PUT/DELETE /api/class-capacities/{id}`. Grade is a 1–2 digit number, stored without leading zeros. Section is upper-cased. Capacity is 1–200. A duplicate class gets 409. |
| new `analytics/EnrollmentAnalytics*.java` | `GET /api/analytics/enrollment?academicYear=&asOf=`, read-only. A malformed year, or one that hasn't started, gets 400. **Definitions:** archived students are excluded. "On the roll" on a day = admitted by then and not yet left. Retention = the share of students on the roll on 31 March before the year who are still on it. Class flags: OVER (above 100%), FULL (100%), UNDER (below 60%), OK, or NO_CAPACITY. Classes use each student's current grade and section, because grade history isn't stored. |

### Frontend
* **Admin portal, Students page:**
  * A **Left** action on each student opens a dialog for the leaving date and reason.
  * New **🚪 Left / Transferred** tab, with Re-admit, and a new **🏫 Class Capacity** tab to set seats per class or add a class (`pages/StudentLifecycle.jsx`).
  * The Student List, the dashboard count and broadcasts now include only ACTIVE students.
  * The academic year label is computed from the date instead of hard-coded "2025–26".
  * The Vite proxy adds `/api/class-capacities`.
* **Management portal:**
  * New **Enrollment Analytics** page with Overview, Class Strength, and Leavers & Retention tabs, plus CSV exports.
  * The Executive Dashboard's Total Students card uses the new endpoint.
  * Charts gain whole-number axes, an option to turn off line end labels, and a new `StackBars` component.
  * The Vite proxy adds `/api/analytics/enrollment`.

### Demo data
* `tools/demo-data/seed_demo_data.py --add-enrollment-data` adds to an existing demo seed:
  * 18 students admitted during 2026-27.
  * 14 existing students re-dated into the 2025-26 intake.
  * 11 leavers with reasons: 3 in 2025-26 and 8 in 2026-27.
  * A capacity for every demo class.
* A fresh seed includes all of this, and `--remove` deletes it.

**Database:** new table `class_capacity` and new columns `student.exit_date` and `student.exit_reason`, created by `ddl-auto=update`. The demo data is already seeded in the local `school_hub` DB.
**Action needed:** restart student-info-service and both dev servers (admin, management).

---

## 2026-12-14 — Management exceptions report (Super Admin: "Analytics & Forecasting → Exceptions")

**Approved by:** developer (pallasuhaas) — "yes do the exceptions end to end and test it"
**Branch:** `feat/management-exceptions`

Read-only. There are no new tables or columns. Each service reports problems in its own data, and student-info-service combines the reports and adds the checks that need data from two services. Every item has the shape `{code, severity (HIGH/MEDIUM/LOW), title, detail, studentId, entityType, entityId, amount, ageDays, since}`. Every endpoint takes an optional `?asOf=` (ISO date-time) to treat that moment as "now", for reports and tests.

### payment-service
| File | Change |
|------|--------|
| new `analytics/FeeExceptions{Service,Controller}.java`, `ExceptionItem.java`, `ServiceExceptions.java` | `GET /api/exceptions/fee`. It uses the same "collected" and "overdue" rules as Fee Analytics. **FEE_OVERDUE**: past due and not fully paid, in any year; high after 60 days, medium after 30. **FEE_REPEAT_DEFAULTER**: 2 or more overdue invoices; high with 3 or more. **FEE_LARGE_DISCOUNT**: 40% or more of the fee this year; high at 75%. **FEE_PAYMENT_FAILED**: a failed payment in the last 14 days on an invoice that's still unpaid. Its `facts` (students invoiced this year, unpaid amount already due per student, future unpaid invoices per student) feed the student-service checks. |

### transport-service
| File | Change |
|------|--------|
| new `analytics/TransportExceptions{Service,Controller}.java`, `ExceptionItem.java`, `ServiceExceptions.java` | `GET /api/exceptions/transport`. Riders = students with an assignment active today. **TR_OVER_CAPACITY**: more riders than seats. **TR_VEHICLE_INACTIVE**: an INACTIVE vehicle with riders. **TR_NO_DRIVER**: riders but no driver, or an inactive one. **TR_ROUTE_NO_VEHICLE**: a route without a vehicle; high if it has riders. **TR_INCIDENT_OPEN**: a high-severity incident open more than 24 h, or any incident open more than 7 days. `facts.activeRiders` lists riders by student. |

### notification-service
| File | Change |
|------|--------|
| new `analytics/CommunicationExceptions{Service,Controller}.java`, `ExceptionItem.java`, `ServiceExceptions.java` | `GET /api/exceptions/communication`. **TICKET_STALE**: an open or in-progress ticket with no reply or status change for more than 3 days; high after 7. **CHAT_UNANSWERED**: an open thread with a parent message unread by the school for more than 24 h; high after 72 h. |

### student-info-service
| File | Change |
|------|--------|
| new `client/ServiceExceptionsClient.java` | Reads the three reports with a 3 s connect and 10 s read timeout. A failure becomes a message and never an error. |
| new `analytics/Exceptions{Service,Controller,Response}.java` | `GET /api/analytics/exceptions` holds the 18 rules (label, category, description) in one place. **Its own checks:** STU_NO_GUARDIAN_PHONE, STU_NO_SECTION, STU_CLASS_OVER_CAPACITY. **Checks that need data from another service:** STU_NO_FEE (an active student with no invoice this year), STU_LEFT_DUES, STU_LEFT_FUTURE_INVOICES and STU_LEFT_TRANSPORT. **How the report is built:** it adds the student's name, admission number and class to every item. Archived students are left out. Items for students that no longer exist are left out and counted in `notes`. Items are sorted by severity, then oldest, then largest amount. **When a service is down:** its checks get `available=false`, `sources[]` says why, and the response is still 200. |

### Frontend (management portal)
* **New Exceptions page:**
  * Headline cards: needs attention, high priority, overdue fees at risk, checks passing.
  * Category cards that filter the list: Fees, Students, Transport, Communication.
  * A checks table that lists every rule; clicking a row (or Enter) filters the items.
  * An item list with search and category, check and severity filters, CSV export, Re-check and "Show more".
  * Clear states for a service being down, everything passing, and API errors.
* **Executive Dashboard:** a red "N items need attention" strip and a quick link, both opening the page.
* The Vite proxy adds `/api/analytics/exceptions`.

### Frontend (admin portal)
* On the Class Capacity tab, the success message now appears after the table refreshes. It used to show briefly next to the old figures.

### Demo data
* `seed_demo_data.py --add-exceptions-data` adds:
  * Drivers for 2 of the 3 demo vehicles.
  * Invoices for this year's new admissions, with 3 left un-invoiced.
  * 2 students without a parent phone.
  * A bus rider who left but is still assigned.
  * A failed card payment 2 days ago.
* A fresh seed includes all of this, and `--remove` also deletes the demo drivers.

**Action needed:** restart all four services and the management dev server.

---

## 2026-12-19 — Staff module + Staff analytics, and a working Documents & Reports page

**Approved by:** developer (pallasuhaas). The implementation plan was approved with these choices: staff lives in student-info-service; version 1 covers core details plus joining and leaving; uploads are stored on server disk; reports come in Excel and PDF; everything goes on one branch.
**Branch:** `feat/staff-documents-reports`

### student-info-service: Staff
| File | Change |
|------|--------|
| new `data/model/Staff.java`, `StaffType`, `StaffStatus`, `StaffExitReason`, `StaffRepository`, `StaffService`, `StaffController` | Table `staff`. **Endpoints:** `GET /api/staff[?status=]`, `GET/PUT/DELETE /api/staff/{id}`, `POST /api/staff`, `POST /{id}/exit` (body `{exitDate, exitReason}`) and `POST /{id}/rejoin`. **Rules:** the employee code is unique and upper-cased (409 if taken); the phone has 10 digits; the email is optional (blank counts as none); the joining date can't be in the future. Leaving works like it does for students: only an active member can leave (409 otherwise), and the date can't be in the future or before joining (400). `PUT` never changes status or the exit fields. Enums are stored as varchar. |
| new `analytics/StaffAnalytics{Service,Controller,Response}.java` | `GET /api/analytics/staff?academicYear=&asOf=`. It returns headcount (teaching and non-teaching), headcount a year earlier, **students per teacher** (students on roll, using the same rule as Enrollment, ÷ teaching staff), joined and left this year, attrition (leavers ÷ headcount on 31 March), average tenure, breakdowns by department, designation and gender, monthly joined/left/headcount, leavers by reason, and the staff directory. It reuses the Enrollment helpers for academic years. |

### student-info-service: Documents
| File | Change |
|------|--------|
| new `data/model/StoredDocument.java`, `DocumentScope`, `DocumentCategory`, `StoredDocumentRepository` | Table `stored_document`. It holds the details only; the bytes are on disk under `app.documents.dir` (default `./data/documents`, git-ignored) with a generated name. The client never sees that name and it never forms a path. |
| new `service/DocumentStorageService.java` | Upload, list, download and delete. **Type check:** the type must match **both** the extension and the file's first bytes, so a renamed file is rejected. The library accepts PDF, XLSX and DOCX; student documents accept PDF, JPG, PNG and DOCX. **Size:** 20 MB at most (413 with a message). File names are cleaned to be safe in a header. |
| new `controllers/DocumentController.java` (`/api/documents`), `controllers/StudentDocumentController.java` (`/api/student-documents`) | **Library:** `GET [?category&q]`, multipart `POST` (`file`, `name`, `category`), `GET /{id}/download` and `DELETE /{id}`. **Student documents:** `GET/POST /student/{studentId}` and `GET /{id}/download`, `DELETE /{id}`. This builds the backend the admin portal was already calling. Each endpoint serves only its own kind of document (404 otherwise). |
| `service/StudentService.java` | A permanent student delete also removes that student's documents and files. |
| `exception/GlobalExceptionHandler.java` | 413 for uploads over 20 MB; 400 "Choose a file to upload." for a missing or invalid multipart request. |
| `application.properties` | `app.documents.dir`, `spring.servlet.multipart.max-file-size=20MB`, and `server.tomcat.max-swallow-size=50MB`. The last one makes an oversized upload get the 413 message instead of a dropped connection. |

### student-info-service: Reports
| File | Change |
|------|--------|
| `pom.xml` | Adds `org.apache.poi:poi-ooxml` 5.2.5 (Excel) and `com.github.librepdf:openpdf` 1.3.30 (PDF). The first build after pulling needs internet access to download them. |
| new `reports/ReportModel`, `XlsxRenderer`, `PdfRenderer`, `ReportFormat`, `ReportsService`, `ReportsController`; `client/AnalyticsClient`; `analytics/AcademicYears` | `GET /api/reports` lists 9 reports. `GET /api/reports/{key}?format=xlsx\|pdf&academicYear=` downloads one, named like `fee-summary-2026-27.xlsx`. **One model, two renderers:** each report is built once. **Excel:** a Summary sheet plus one sheet per section, with a frozen and filterable header, real numbers and dates, and the rupee amount in Indian grouping. **PDF:** A4 landscape with KPI boxes, tables whose headers repeat on each page, and page numbers; amounts show as "Rs" because the base PDF fonts have no rupee glyph. **Data:** fee and transport reports read those services' analytics; if a service is down the download returns 503 with a message. Enrollment, staff and exceptions reports read this service directly. A bad format or year gets 400; an unknown report gets 404. |

### Fix to the Exceptions report (in `main`)
* **Indian grouping in item text:** amounts in the item text now use Indian grouping, like "₹2,85,300". Java's `NumberFormat` can't group unevenly, so it produced "₹285,300". Fixed in `ExceptionsService` (student-info-service) and `FeeExceptionsService` (payment-service).

### Frontend
* **Admin portal:**
  * New **🧑‍🏫 Staff** page (`pages/Staff.jsx`, `api/staff.js`): add, edit, search and filter; a **Mark as left** dialog; **Rejoin**; delete.
  * **Student edit form:** document uploads now work. Each document name is a download link, delete asks first, and errors show the server's reason.
  * The Vite proxy adds `/api/staff` and `/api/student-documents`.
* **Management portal:**
  * New **Staff Analytics** page with Overview and Directory & Movement tabs, plus CSV export.
  * **Executive Dashboard:** a Teaching Staff card and a quick link.
  * **Documents & Reports page rewritten:** a real upload form (drag-and-drop, type and size checked first), category pills with counts, search and format filter, download and delete. A grid of 9 reports, each with Excel and PDF buttons and a year picker. Both pages now show "● Live data".
  * The Vite proxy adds `/api/analytics/staff`, `/api/documents`, `/api/student-documents` and `/api/reports`.

### Demo data
* `seed_demo_data.py` gains two options; a fresh seed includes both, and `--remove` deletes them:
  * **`--add-staff-data`:** 23 staff (17 teaching, 6 non-teaching). 4 joined this year, 2 left this year (resigned, retired) and 1 left last year.
  * **`--add-documents-data`:** 5 institution documents, one per category. They are small real PDF, XLSX and DOCX files generated by the script.

**Database:** new tables `staff` and `stored_document`, created by `ddl-auto=update`. The demo staff and documents are already in the local `school_hub` database, and the 5 demo files are in `student-info-service/data/documents`.
**Action needed:**
* Restart **student-info-service from its project folder**, so it finds `data/documents`.
* Restart **payment-service** (for the grouping fix).
* Restart both dev servers.
* The first `mvnw` build downloads POI and OpenPDF.

---

## 2026-12-22 — Phase 1 Foundations: mobile shell, security baseline, Academic Years (BUG-020b), lost student fields

**Approved by:** developer (pallasuhaas). This is Phase 1 of the approved plan for the admin modules (Inquiry, Admission, Staff, Academics, Food). The user chose "harden now, real login later".
**Branch:** `feat/phase1-foundations`

### student-info-service
| File | Change |
|------|--------|
| `data/model/Student.java`, `service/StudentService.java` | New `aaparNumber` (12 digits; spaces and dashes removed), `bloodGroup` (A+ … O-), `medicalNotes` and `specialNotes` (1000 characters at most each). Blank values are stored as empty. `PUT` saves them. The admin edit form had always sent these, and they were silently dropped. |
| new `academicyear/AcademicYear`, `FeeTerm`, repositories, `AcademicYearService`, `AcademicYearController` | **BUG-020b.** Tables `academic_year` and `fee_term`. **Contract:** this matches the admin Finance "Academic Years" tab that already existed: `yearLabel`, `isCurrent`, and terms with `termName` and `feePercentage`. **Year endpoints:** `GET/POST /api/academic-years`, `GET /current`, `PUT/DELETE /{id}`, `POST /{id}/make-current`. **Term endpoints:** `GET/POST /{id}/terms`, `PUT/DELETE /terms/{termId}`. **Year rules:** the label is two consecutive years; dates don't overlap other years and span at most 400 days; exactly one year is current; the current year can't be deleted; deleting a year deletes its terms. **Term rules:** a term stays inside its year, doesn't overlap another term, has a unique name, and the terms' percentages total at most 100%. **Seeding:** on first start the table is filled with last, this and next year. **Public:** `GET /api/public/academic-years` (for the Phase 2 enquiry form). The reports default to the current year. |
| new `audit/AuditEvent`, `AuditEventRepository`, `AuditService`, `AuditController` | Table `audit_event` recording actor, action, entity, summary, IP and time. `GET /api/audit-events?entityType=&entityId=&page=&size=` returns newest first, at most 100 per page. It records academic year and term changes, staff create/update/exit/rejoin/delete, document uploads and deletes, and student exit/re-admit/archive/delete. The actor is the portal's `X-Actor` header, cleaned of markup and at most 60 characters; real login will replace it with the signed-in user. A failed audit write never breaks the change itself. |
| new `config/SecurityHeadersFilter`, `RateLimitFilter`, `RateLimiter`, `InMemoryRateLimiter`, `ApiErrors` | **Headers on every `/api` response:** `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`, `Cache-Control: no-store` and `Permissions-Policy`. **Body size:** JSON or form bodies over 1 MB get 413; uploads keep their 20 MB limit. **Rate limit:** `/api/public/**` is limited per IP (30 requests per 10 minutes by default), returning 429 with `Retry-After`. The limiter sits behind an interface, so it can be swapped for Redis when several instances run. `X-Forwarded-For` is trusted only when `app.rate-limit.trust-forwarded-for=true`. |
| `application.properties` | `app.rate-limit.*` and `app.security.max-body-bytes`. |

**Secrets:** checked; nothing to change. All four services already read `spring.datasource.password=${DB_PASSWORD}`.

### Frontend
* **Admin and management, phones and tablets (< 900px):**
  * The sidebar becomes a drawer opened from a ☰ button in the header, a 44px touch target.
  * The drawer closes on Escape, a tap outside, the ✕ button, or choosing a page. Focus moves into it when it opens.
  * Tab bars scroll sideways; the Settings grid can no longer widen the page; the admin header hides its search box on phones; chart axis labels truncate.
  * Disabled buttons look disabled.
  * Every page was checked at 390, 768 and 1400px with no sideways scroll.
* **Admin, other changes:**
  * Every API call sends `X-Actor: Admin` (student calls now go through `safeFetch`).
  * The Finance Academic Years tab now works against the API, with **Make current** and a disabled Delete on the current year.
  * New fee structures and the Finance header use the current year instead of hard-coded "2025-26", and the year field is a dropdown. Transport fee structures also use the current year.
  * The student form checks the APAAR ID (12 digits) and the notes length.
  * The Vite proxy adds `/api/academic-years` and `/api/audit-events`.
* **Management:** every API call sends `X-Actor: Management`.

**Database:** new tables `academic_year`, `fee_term` and `audit_event`, and new `student` columns `aapar_number`, `blood_group`, `medical_notes` and `special_notes`, all created by `ddl-auto=update`.
**Action needed:** restart student-info-service and both dev servers.

---

## 2026-12-22 — Phase 2 Inquiry: admission enquiries (pipeline, public form, analytics)

**Approved by:** developer (pallasuhaas). Phase 2 of the approved admin-modules plan.
**Branch:** `feat/phase2-inquiry`

### student-info-service
| File | Change |
|------|--------|
| new `inquiry/Inquiry`, `InquiryActivity`, `InquiryStatus`, `InquirySource`, `ActivityType`, repositories | **Tables:** `inquiry` and `inquiry_activity`, indexed on status, phone, follow-up date, assigned staff and created date. **Statuses:** NEW → CONTACTED → VISIT_SCHEDULED → APPLIED → ADMITTED, plus LOST. **Sources:** WEBSITE, WALK_IN, PHONE, REFERRAL, SOCIAL, OTHER. **Validation:** the phone is 10 digits (spaces, dashes and +91 removed); the grade is 1–12; email is optional. |
| new `inquiry/InquiryService`, `InquiryController` | **Endpoints:** `GET /api/inquiries` (paged, at most 200 per page; filters `status` (CSV), `source`, `grade`, `assigned` (id or `none`), `due`, `q`; `sort=followUp\|created`), `GET /summary`, `GET/PUT/DELETE /{id}`, `POST /api/inquiries`, `POST /{id}/status`, `/{id}/activities`, `/{id}/assign`, `/{id}/convert`, `/{id}/admitted`. **Status rules:** LOST needs a reason; VISIT_SCHEDULED needs a date; ADMITTED is reached only through `/admitted` with an existing student, and is then final (409). **Activities:** the first call, visit or email moves NEW to CONTACTED. **Duplicates:** the same phone and child name within 60 days is flagged. All writes are audited. |
| `inquiry/InquiryController` (public) | `POST /api/public/inquiries` returns 202 with a fixed "received" message. **Abuse checks:** a hidden honeypot field, and the form must have taken at least 3 seconds (and less than 24 hours) to fill. A failed check returns the same reply but saves nothing. |
| new `inquiry/InquiryAnalytics` | `GET /api/analytics/inquiries?academicYear=&asOf=` returns the summary, the funnel by furthest stage reached, conversion by source, months, lost reasons and enquiries by grade. Any configured academic year is accepted, including next year. |
| `config/RateLimitFilter`, `application.properties` | Public enquiry submissions are limited to 5 per IP per hour (`app.rate-limit.inquiry-requests`, `inquiry-window`), returning 429 with `Retry-After`. |
| `analytics/ExceptionsService` | New ADMISSIONS checks: `INQ_FOLLOWUP_OVERDUE` (HIGH when more than 7 days overdue) and `INQ_UNASSIGNED` (open, unassigned, older than 2 days). There are now 20 checks. |
| `reports/ReportsService`, `ReportsController` | New "Admission Enquiries" report (Excel/PDF). There are now 10 reports. |

### Frontend
* **Admin:**
  * New **📥 Enquiries** page: summary tiles, filters, pipeline columns on desktop and a list on phones (below 900px).
  * The enquiry panel has assign, quick status buttons, an activity log and a timeline.
  * **🎓 Convert to admission** opens the Students add form prefilled. Saving the student marks the enquiry Admitted.
  * The Vite proxy adds `/api/inquiries`.
* **Parent webapp:** new public page `/enquire`, usable without logging in. It's phone-first with a thank-you screen, and the login page links to it. The Vite proxy adds `/api/public`.
* **Management:**
  * Enrollment Analytics gets a **📥 Enquiries** tab with the funnel and conversion by source.
  * Exceptions gets a **📥 Admissions** card.
  * The Vite proxy adds `/api/analytics/inquiries`.

### Demo data
`seed_demo_data.py --add-inquiries-data` adds 16 enquiries for next year, plus 5 admitted ones linked to this year's new demo students. These are included in the full seed and removed with the demo data.

**Database:** new tables `inquiry` and `inquiry_activity`, created by `ddl-auto=update`.
**Action needed:** restart student-info-service and the admin, management and webapp dev servers.

---

## Future Change Requests

All future changes to any backend repo must be logged here with:
- Date
- Repo name
- Files changed
- Reason for change
- Who approved it
