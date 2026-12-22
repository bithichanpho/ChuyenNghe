-- Tài khoản cũ để NULL: không suy diễn consent hồi tố.
ALTER TABLE users
    ADD COLUMN terms_accepted_at TIMESTAMP WITHOUT TIME ZONE NULL,
    ADD COLUMN terms_version VARCHAR(30) NULL,
    ADD COLUMN privacy_version VARCHAR(30) NULL;
