-- V5: orders, farmer sub-orders, order items, status history

CREATE TABLE orders (
    id                     UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    order_number           VARCHAR(30)   NOT NULL UNIQUE,
    user_id                UUID          NOT NULL,
    status                 VARCHAR(20)   NOT NULL DEFAULT 'PLACED',
    payment_method         VARCHAR(20)   NOT NULL,
    subtotal               NUMERIC(12,2) NOT NULL,
    delivery_charge        NUMERIC(10,2) NOT NULL DEFAULT 0,
    total_amount           NUMERIC(12,2) NOT NULL,
    shipping_name          VARCHAR(150)  NOT NULL,
    shipping_phone         VARCHAR(20)   NOT NULL,
    shipping_address_line1 VARCHAR(255)  NOT NULL,
    shipping_address_line2 VARCHAR(255),
    shipping_city          VARCHAR(100)  NOT NULL,
    shipping_district      VARCHAR(100),
    shipping_state         VARCHAR(100)  NOT NULL,
    shipping_pincode       VARCHAR(10)   NOT NULL,
    idempotency_key        VARCHAR(100),
    cancellation_reason    VARCHAR(500),
    cancelled_at           TIMESTAMPTZ,
    created_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT fk_orders_user
        FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT chk_orders_status
        CHECK (status IN ('PLACED', 'COMPLETED', 'CANCELLED')),
    CONSTRAINT chk_orders_payment_method
        CHECK (payment_method IN ('ONLINE', 'COD')),
    CONSTRAINT chk_orders_amounts
        CHECK (subtotal >= 0 AND delivery_charge >= 0
               AND total_amount = subtotal + delivery_charge),
    CONSTRAINT uq_orders_user_idempotency UNIQUE (user_id, idempotency_key)
);

CREATE INDEX idx_orders_user_created ON orders (user_id, created_at DESC);

CREATE TABLE farmer_orders (
    id              UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id        UUID          NOT NULL,
    farmer_id       UUID          NOT NULL,
    status          VARCHAR(30)   NOT NULL DEFAULT 'PLACED',
    subtotal        NUMERIC(12,2) NOT NULL,
    delivery_charge NUMERIC(10,2) NOT NULL DEFAULT 0,
    total_amount    NUMERIC(12,2) NOT NULL,
    status_reason   VARCHAR(500),
    delivered_at    TIMESTAMPTZ,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT fk_farmer_orders_order
        FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE CASCADE,
    CONSTRAINT fk_farmer_orders_farmer
        FOREIGN KEY (farmer_id) REFERENCES farmer_profiles (id),
    CONSTRAINT uq_farmer_orders_order_farmer UNIQUE (order_id, farmer_id),
    CONSTRAINT chk_farmer_orders_status
        CHECK (status IN ('PLACED', 'CONFIRMED', 'PROCESSING', 'PACKED', 'SHIPPED',
                          'OUT_FOR_DELIVERY', 'DELIVERED', 'REJECTED',
                          'CANCELLED', 'RETURNED')),
    CONSTRAINT chk_farmer_orders_amounts
        CHECK (subtotal >= 0 AND delivery_charge >= 0
               AND total_amount = subtotal + delivery_charge)
);

-- Farmer dashboard: "my orders by status"
CREATE INDEX idx_farmer_orders_farmer_status ON farmer_orders (farmer_id, status);

CREATE TABLE order_items (
    id              UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    farmer_order_id UUID          NOT NULL,
    product_id      UUID          NOT NULL,
    product_name    VARCHAR(200)  NOT NULL,
    unit            VARCHAR(20)   NOT NULL,
    unit_price      NUMERIC(10,2) NOT NULL,
    quantity        NUMERIC(10,2) NOT NULL,
    line_total      NUMERIC(12,2) NOT NULL,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT fk_order_items_farmer_order
        FOREIGN KEY (farmer_order_id) REFERENCES farmer_orders (id) ON DELETE CASCADE,
    CONSTRAINT fk_order_items_product
        FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT uq_order_items_farmer_order_product UNIQUE (farmer_order_id, product_id),
    CONSTRAINT chk_order_items_unit
        CHECK (unit IN ('KG', 'GRAM', 'LITRE', 'PACKET', 'PIECE')),
    CONSTRAINT chk_order_items_price    CHECK (unit_price > 0),
    CONSTRAINT chk_order_items_quantity CHECK (quantity > 0),
    CONSTRAINT chk_order_items_total
        CHECK (line_total = ROUND(unit_price * quantity, 2))
);

CREATE INDEX idx_order_items_product ON order_items (product_id);

CREATE TABLE farmer_order_status_history (
    id              UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    farmer_order_id UUID         NOT NULL,
    status          VARCHAR(30)  NOT NULL,
    changed_by      UUID,
    note            VARCHAR(500),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT fk_status_history_farmer_order
        FOREIGN KEY (farmer_order_id) REFERENCES farmer_orders (id) ON DELETE CASCADE,
    CONSTRAINT fk_status_history_user
        FOREIGN KEY (changed_by) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT chk_status_history_status
        CHECK (status IN ('PLACED', 'CONFIRMED', 'PROCESSING', 'PACKED', 'SHIPPED',
                          'OUT_FOR_DELIVERY', 'DELIVERED', 'REJECTED',
                          'CANCELLED', 'RETURNED'))
);

CREATE INDEX idx_status_history_farmer_order
    ON farmer_order_status_history (farmer_order_id, created_at);