-- Dev/test seed accounts, applied only with the dev profile (application-dev.properties).
-- Passwords are stored as BCrypt hashes only; the dev password is documented in docs/local-setup.md.

INSERT INTO users (email, password_hash, full_name, role, active, must_change_password)
VALUES ('admin@onboarding.local', '$2a$10$ENeaTZ7Os5iJFtfmiCi/TOgUa6nxeaQc0g6ZCAOiFKyQ6gq4rgQ/2',
        'Ada Admin', 'ADMIN', TRUE, FALSE);

INSERT INTO users (email, password_hash, full_name, role, active, must_change_password)
VALUES ('manager@onboarding.local', '$2a$10$6U0ZWwiuPziAgMYLe61vcODgUck4J8rL8hIntIIBFi/EELkxQbaWG',
        'Morgan Manager', 'MANAGER', TRUE, FALSE);

INSERT INTO users (email, password_hash, full_name, role, manager_id, start_date, active, must_change_password)
VALUES ('recruit@onboarding.local', '$2a$10$9zF4j.X3B1znSk1b5NNU/ulO6QP/y.Xg/nbPBzmJ4le0xBjWS.axC',
        'Riley Recruit', 'RECRUIT', (SELECT id FROM users WHERE email = 'manager@onboarding.local'),
        CURRENT_DATE, TRUE, FALSE);
