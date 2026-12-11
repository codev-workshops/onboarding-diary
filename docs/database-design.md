# Database design

- Engine: H2 in-memory (`jdbc:h2:mem:diary`) for local dev and tests; override with `DB_URL` etc. (see `.env.example`).
- Schema owned by Flyway (`backend/src/main/resources/db/migration`). Hibernate runs with `ddl-auto=validate` — it never
  creates or alters tables.
- Naming: `snake_case` tables and columns; scripts named `V<n>__<description>.sql`; never edit an applied script.

## Migrations

| Version | Script             | Purpose                                         |
| ------- | ------------------ | ----------------------------------------------- |
| 1       | `V1__baseline.sql` | `app_metadata` key/value table; proves Flyway runs. |

## Tables

### `app_metadata`
| Column       | Type         | Notes                    |
| ------------ | ------------ | ------------------------ |
| `meta_key`   | VARCHAR(100) | PK                       |
| `meta_value` | VARCHAR(255) | NOT NULL                 |
| `created_at` | TIMESTAMP    | NOT NULL, default now    |

_Feature tables (users, tasks, issues, feedback, notes) are designed in [database-schema.md](./database-schema.md) and added by later migrations._
