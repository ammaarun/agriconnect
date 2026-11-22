-- V7: reviews, notifications, complaints, inventory transactions

CREATE TABLE reviews (
    id            UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    order_item_id UUID         NOT NULL UNIQUE,
    product_id    UUID         NOT NULL,
    user_id       UUID         NOT NULL,
    rating        INTEGER      NOT NULL,
    comment       VARCHAR(1000),
    status        VARCHAR(20)  NOT NULL DEFAULT 'VISIBLE',
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT fk_reviews_order_item
        FOREIGN KEY (order_item_id) REFERENCES order_items (id),
    CONSTRAINT fk_reviews_product
        FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT fk_reviews_user
        FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT chk_reviews_rating CHECK (rating BETWEEN 1 AND 5),
    CONSTRAINT chk_reviews_status CHECK (status IN ('VISIBLE', 'HIDDEN'))
);

CREATE INDEX idx_reviews_product_status ON reviews (product_id, status);
CREATE INDEX idx_reviews_user ON reviews (user_id);

CREATE TABLE notifications (
    id             UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id        UUID         NOT NULL,
    type           VARCHAR(40)  NOT NULL,
    title          VARCHAR(150) NOT NULL,
    message        VARCHAR(500) NOT NULL,
    reference_id   UUID,
    is_read        BOOLEAN      NOT NULL DEFAULT FALSE,
    read_at        TIMESTAMPTZ,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT fk_notifications_user
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT chk_notifications_type
        CHECK (type IN ('REGISTRATION', 'NEW_ORDER', 'ORDER_CONFIRMED',
                        'ORDER_SHIPPED', 'PAYMENT_SUCCESS', 'PAYMENT_FAILED',
                        'ORDER_CANCELLED', 'STOCK_UPDATE', 'GENERAL'))
);

CREATE INDEX idx_notifications_user_read
    ON notifications (user_id, is_read, created_at DESC);

CREATE TABLE complaints (
    id             UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id        UUID         NOT NULL,
    order_id       UUID,
    subject        VARCHAR(200) NOT NULL,
    description    TEXT         NOT NULL,
    status         VARCHAR(20)  NOT NULL DEFAULT 'OPEN',
    admin_response VARCHAR(1000),
    resolved_by    UUID,
    resolved_at    TIMESTAMPTZ,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT fk_complaints_user
        FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_complaints_order
        FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT fk_complaints_resolved_by
        FOREIGN KEY (resolved_by) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT chk_complaints_status
        CHECK (status IN ('OPEN', 'IN_REVIEW', 'RESOLVED', 'CLOSED'))
);

CREATE INDEX idx_complaints_user ON complaints (user_id);
CREATE INDEX idx_complaints_status ON complaints (status);

CREATE TABLE inventory_transactions (
    id              UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    product_id      UUID          NOT NULL,
    farmer_order_id UUID,
    type            VARCHAR(30)   NOT NULL,
    quantity_change NUMERIC(10,2) NOT NULL,
    quantity_after  NUMERIC(10,2) NOT NULL,
    note            VARCHAR(500),
    created_by      UUID,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT fk_inventory_product
        FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT fk_inventory_farmer_order
        FOREIGN KEY (farmer_order_id) REFERENCES farmer_orders (id),
    CONSTRAINT fk_inventory_created_by
        FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT chk_inventory_type
        CHECK (type IN ('INITIAL', 'RESTOCK', 'ADJUSTMENT', 'SALE',
                        'CANCELLATION_RESTORE')),
    CONSTRAINT chk_inventory_change_nonzero CHECK (quantity_change <> 0),
    CONSTRAINT chk_inventory_after CHECK (quantity_after >= 0),
    CONSTRAINT chk_inventory_sign CHECK (
        (type = 'SALE' AND quantity_change < 0)
        OR (type IN ('INITIAL', 'RESTOCK', 'CANCELLATION_RESTORE') AND quantity_change > 0)
        OR type = 'ADJUSTMENT'
    )
);

CREATE INDEX idx_inventory_product_created
    ON inventory_transactions (product_id, created_at DESC);
CREATE INDEX idx_inventory_farmer_order ON inventory_transactions (farmer_order_id);