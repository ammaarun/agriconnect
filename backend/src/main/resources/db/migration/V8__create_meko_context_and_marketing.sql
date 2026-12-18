-- V8: Meko Universal Context Engine links and Agentic Marketing campaign cycles

CREATE TABLE meko_context_links (
    id              UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID         NOT NULL,
    context_scope   VARCHAR(40)  NOT NULL,
    datapack_id     VARCHAR(120) NOT NULL,
    datapack_name   VARCHAR(150) NOT NULL,
    conversation_id VARCHAR(120),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT fk_meko_links_user
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT uq_meko_links_user_scope
        UNIQUE (user_id, context_scope),
    CONSTRAINT chk_meko_links_scope
        CHECK (context_scope IN ('FARM_MARKETING', 'CONSUMER_ASSISTANT'))
);

CREATE TABLE marketing_campaigns (
    id                       UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    farmer_id                UUID          NOT NULL,
    target_product_id        UUID,
    meko_datapack_id         VARCHAR(120)  NOT NULL,
    cycle_number             INTEGER       NOT NULL,
    objective                VARCHAR(300)  NOT NULL,
    target_segment           VARCHAR(200)  NOT NULL,
    campaign_title           VARCHAR(200)  NOT NULL,
    promo_message            TEXT          NOT NULL,
    recommended_discount_pct NUMERIC(5,2)  NOT NULL DEFAULT 0.00,
    meko_learnings_used      TEXT,
    decision_trace           TEXT          NOT NULL,
    status                   VARCHAR(20)   NOT NULL DEFAULT 'GENERATED',
    conversions_count        INTEGER       NOT NULL DEFAULT 0,
    revenue_impact           NUMERIC(12,2) NOT NULL DEFAULT 0.00,
    outcome_notes            TEXT,
    created_at               TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at               TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT fk_campaigns_farmer
        FOREIGN KEY (farmer_id) REFERENCES farmer_profiles (id) ON DELETE CASCADE,
    CONSTRAINT fk_campaigns_product
        FOREIGN KEY (target_product_id) REFERENCES products (id) ON DELETE SET NULL,
    CONSTRAINT chk_campaigns_cycle CHECK (cycle_number >= 1),
    CONSTRAINT chk_campaigns_discount CHECK (recommended_discount_pct >= 0 AND recommended_discount_pct <= 80),
    CONSTRAINT chk_campaigns_status CHECK (status IN ('GENERATED', 'COMPLETED'))
);

CREATE INDEX idx_campaigns_farmer_cycle
    ON marketing_campaigns (farmer_id, cycle_number DESC);
