-- V12: Phase 25 additive B-tree indexes for unindexed foreign key columns

CREATE INDEX IF NOT EXISTS idx_complaints_order_id
    ON complaints (order_id);

CREATE INDEX IF NOT EXISTS idx_complaints_resolved_by
    ON complaints (resolved_by);

CREATE INDEX IF NOT EXISTS idx_farmer_order_status_history_changed_by
    ON farmer_order_status_history (changed_by);

CREATE INDEX IF NOT EXISTS idx_inventory_transactions_created_by
    ON inventory_transactions (created_by);

CREATE INDEX IF NOT EXISTS idx_marketing_campaigns_target_product_id
    ON marketing_campaigns (target_product_id);

CREATE INDEX IF NOT EXISTS idx_meko_context_artifacts_source_campaign_id
    ON meko_context_artifacts (source_campaign_id);
