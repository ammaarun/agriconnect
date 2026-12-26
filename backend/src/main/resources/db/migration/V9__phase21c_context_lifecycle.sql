-- V9: Phase 21C structured context preferences, Meko artifact lifecycle, and windowed search topics
-- Strictly additive; does not modify V1-V8 migrations or existing tables.

CREATE TABLE user_context_preferences (
    id                          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id                     UUID         NOT NULL,
    context_scope               VARCHAR(40)  NOT NULL,
    farming_preference          VARCHAR(20)  NOT NULL DEFAULT 'ANY',
    budget_band                 VARCHAR(20)  NOT NULL DEFAULT 'STANDARD',
    preferred_categories        VARCHAR(500),
    preferred_units             VARCHAR(120),
    quality_tags                VARCHAR(300),
    target_segment_hint         VARCHAR(200),
    max_acceptable_discount_pct NUMERIC(5,2),
    seasonal_focus              VARCHAR(150),
    surplus_categories          VARCHAR(500),
    auto_apply_demand_brief     BOOLEAN      NOT NULL DEFAULT TRUE,
    sanitized_note              VARCHAR(300),
    opaque_agent_key            VARCHAR(80),
    rotation_nonce              INTEGER      NOT NULL DEFAULT 1,
    version                     INTEGER      NOT NULL DEFAULT 1,
    expires_at                  TIMESTAMPTZ  NOT NULL,
    created_at                  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at                  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT fk_ucp_user
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT uq_ucp_user_scope
        UNIQUE (user_id, context_scope),
    CONSTRAINT chk_ucp_scope
        CHECK (context_scope IN ('CONSUMER_ASSISTANT', 'FARM_MARKETING')),
    CONSTRAINT chk_ucp_farming_pref
        CHECK (farming_preference IN ('ANY', 'ORGANIC', 'NATURAL', 'CONVENTIONAL')),
    CONSTRAINT chk_ucp_budget_band
        CHECK (budget_band IN ('VALUE', 'STANDARD', 'PREMIUM')),
    CONSTRAINT chk_ucp_max_discount
        CHECK (max_acceptable_discount_pct IS NULL OR (max_acceptable_discount_pct >= 0 AND max_acceptable_discount_pct <= 50)),
    CONSTRAINT chk_ucp_version
        CHECK (version >= 1),
    CONSTRAINT chk_ucp_nonce
        CHECK (rotation_nonce >= 1)
);

CREATE INDEX idx_ucp_expires_at ON user_context_preferences (expires_at);

CREATE TABLE meko_context_artifacts (
    id                 UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    context_scope      VARCHAR(40)  NOT NULL,
    owner_user_id      UUID,
    source_campaign_id UUID,
    datapack_id        VARCHAR(120) NOT NULL,
    agent_id           VARCHAR(120) NOT NULL,
    conversation_id    VARCHAR(120),
    artifact_type      VARCHAR(30)  NOT NULL,
    artifact_key       VARCHAR(160) NOT NULL,
    external_id        VARCHAR(160),
    schema_version     VARCHAR(20)  NOT NULL DEFAULT '2.0',
    content_checksum   VARCHAR(64)  NOT NULL,
    status             VARCHAR(30)  NOT NULL DEFAULT 'ACTIVE',
    retry_count        INTEGER      NOT NULL DEFAULT 0,
    last_error         VARCHAR(500),
    last_attempt_at    TIMESTAMPTZ,
    expires_at         TIMESTAMPTZ  NOT NULL,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT fk_mca_owner_user
        FOREIGN KEY (owner_user_id) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT fk_mca_campaign
        FOREIGN KEY (source_campaign_id) REFERENCES marketing_campaigns (id) ON DELETE SET NULL,
    CONSTRAINT chk_mca_scope
        CHECK (context_scope IN ('CONSUMER_ASSISTANT', 'FARM_MARKETING', 'SHARED_BRIDGE')),
    CONSTRAINT chk_mca_artifact_type
        CHECK (artifact_type IN ('KB_DOCUMENT', 'MEMORY')),
    CONSTRAINT chk_mca_status
        CHECK (status IN ('ACTIVE', 'SUPERSEDED', 'DELETE_PENDING', 'EXPIRED', 'DELETE_FAILED')),
    CONSTRAINT chk_mca_retry_count
        CHECK (retry_count >= 0)
);

CREATE UNIQUE INDEX uq_mca_active_slot
    ON meko_context_artifacts (context_scope, datapack_id, agent_id, artifact_type, artifact_key)
    WHERE status = 'ACTIVE';

CREATE INDEX idx_mca_reconcile
    ON meko_context_artifacts (status, expires_at, last_attempt_at);

CREATE INDEX idx_mca_owner_scope
    ON meko_context_artifacts (owner_user_id, context_scope, status);

CREATE TABLE search_topic_daily_counts (
    id              UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    sanitized_topic VARCHAR(80) NOT NULL,
    bucket_date     DATE        NOT NULL,
    search_count    INTEGER     NOT NULL DEFAULT 1,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_stdc_topic_date
        UNIQUE (sanitized_topic, bucket_date),
    CONSTRAINT chk_stdc_count
        CHECK (search_count >= 1)
);

CREATE INDEX idx_stdc_bucket_date ON search_topic_daily_counts (bucket_date);
