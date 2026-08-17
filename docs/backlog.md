# Project Backlog - MVP 1.01-week

This backlog contains the essential User Stories (HU) for the first iteration of the project.

## MVP 1.01-week (Foundations)

### HU-001: User Authentication (Login)
**Description:** As a user, I want to be able to log into the application using my credentials to access my information.

**Acceptance Criteria:**
- [ ] User can enter username and password.
- [ ] System validates credentials against `users.json` (initial mockup).
- [ ] System displays an error message for incorrect credentials.
- [ ] System redirects to the main dashboard on successful login.
- [ ] Session is maintained during navigation.

### HU-002: Appointment List (Turnos)
**Description:** As a patient/user, I want to see my scheduled appointments to manage my time.

**Acceptance Criteria:**
- [ ] System fetches appointments from `turnos.json`.
- [ ] List displays: Date, Time, Specialty, and Professional name.
- [ ] The list is updated in real-time or via pull-to-refresh.
- [ ] Empty state is shown if there are no appointments.

### HU-003: Basic Profile View
**Description:** As a user, I want to see my basic information (Name, ID) to verify my identity.

**Acceptance Criteria:**
- [ ] System displays user data fetched during login.
- [ ] Data is read-only for this MVP.
- [ ] Logout button is functional.

### HU-004: Repository Setup (Project Infra)
**Description:** As a developer, I want the project structure to follow Hexagonal Architecture principles to ensure scalability.

**Acceptance Criteria:**
- [ ] Project follows `domain`, `application`, and `infrastructure` package structure.
- [ ] `docs/adr` folder exists and contains ADR-001.
- [ ] GitHub repository `ProyectDistribuidos` is initialized (User Task).
