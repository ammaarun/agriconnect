-- V1: users and role-specific profiles

CREATE TABLE users (
    id            UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    email         VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    full_name     VARCHAR(150) NOT NULL,
    phone         VARCHAR(20),
    role          VARCHAR(20)  NOT NULL,
    status        VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_users_role   CHECK (role IN ('FARMER', 'CONSUMER', 'ADMIN')),
    CONSTRAINT chk_users_status CHECK (status IN ('ACTIVE', 'BLOCKED'))
);

-- Emails are unique regardless of upper/lower case
CREATE UNIQUE INDEX uq_users_email_lower ON users (lower(email));

CREATE TABLE farmer_profiles (
    id               UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id          UUID          NOT NULL UNIQUE,
    farm_name        VARCHAR(150)  NOT NULL,
    farm_description TEXT,
    address_line     VARCHAR(255),
    city             VARCHAR(100),
    district         VARCHAR(100),
    state            VARCHAR(100),
    pincode          VARCHAR(10),
    latitude         NUMERIC(9, 6),
    longitude        NUMERIC(9, 6),
    approval_status  VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    rejection_reason VARCHAR(500),
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT fk_farmer_profiles_user
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT chk_farmer_approval
        CHECK (approval_status IN ('PENDING', 'APPROVED', 'REJECTED'))
);

CREATE INDEX idx_farmer_profiles_approval ON farmer_profiles (approval_status);

CREATE TABLE consumer_profiles (
    id          UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID        NOT NULL UNIQUE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_consumer_profiles_user
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);