CREATE TABLE personal_data_consents (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    accepted_at VARCHAR(40) NOT NULL,
    consent_version VARCHAR(40) NOT NULL,
    privacy_version VARCHAR(40) NOT NULL,
    consent_text TEXT NOT NULL,
    privacy_text TEXT NOT NULL
);
CREATE INDEX personal_data_consents_user_idx ON personal_data_consents(user_id);
