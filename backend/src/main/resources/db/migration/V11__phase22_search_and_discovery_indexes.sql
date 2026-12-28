-- V11: Phase 22 additive indexes for public product search & discovery
-- Built-in PostgreSQL partial B-tree indexes only (no pg_trgm or extension privileges required)

CREATE INDEX IF NOT EXISTS idx_products_public_discovery
    ON products (category_id, farming_type, created_at DESC)
    WHERE approval_status = 'APPROVED' AND is_active = TRUE;

CREATE INDEX IF NOT EXISTS idx_products_public_price
    ON products (price, available_quantity)
    WHERE approval_status = 'APPROVED' AND is_active = TRUE;
