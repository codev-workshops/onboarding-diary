-- Baseline migration. Feature tables are added in later versioned scripts (V2__..., V3__...).
-- Never edit a migration that has already run; add a new one instead.
CREATE TABLE app_metadata (
    meta_key   VARCHAR(100) PRIMARY KEY,
    meta_value VARCHAR(255) NOT NULL,
    created_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO app_metadata (meta_key, meta_value) VALUES ('schema.baseline', '1');
