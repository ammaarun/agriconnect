-- V6: payments and refunds

CREATE TABLE payments (
    id                  UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id            UUID          NOT NULL,
    amount              NUMERIC(12,2) NOT NULL,
    currency            VARCHAR(3)    NOT NULL DEFAULT 'INR',
    status              VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    razorpay_order_id   VARCHAR(100)  UNIQUE,
    razorpay_payment_id VARCHAR(100)  UNIQUE,
    failure_reason      VARCHAR(500),
    paid_at             TIMESTAMPTZ,
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT fk_payments_order
        FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT chk_payments_amount CHECK (amount > 0),
    CONSTRAINT chk_payments_status
        CHECK (status IN ('PENDING', 'SUCCESS', 'FAILED'))
);

CREATE INDEX idx_payments_order ON payments (order_id);

-- An order can be successfully paid only once
CREATE UNIQUE INDEX uq_payments_one_success_per_order
    ON payments (order_id) WHERE status = 'SUCCESS';

CREATE TABLE refunds (
    id                 UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    payment_id         UUID          NOT NULL,
    farmer_order_id    UUID,
    amount             NUMERIC(12,2) NOT NULL,
    reason             VARCHAR(500),
    status             VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    razorpay_refund_id VARCHAR(100)  UNIQUE,
    processed_at       TIMESTAMPTZ,
    created_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT fk_refunds_payment
        FOREIGN KEY (payment_id) REFERENCES payments (id),
    CONSTRAINT fk_refunds_farmer_order
        FOREIGN KEY (farmer_order_id) REFERENCES farmer_orders (id),
    CONSTRAINT chk_refunds_amount CHECK (amount > 0),
    CONSTRAINT chk_refunds_status
        CHECK (status IN ('PENDING', 'PROCESSED', 'FAILED'))
);

CREATE INDEX idx_refunds_payment ON refunds (payment_id);
CREATE INDEX idx_refunds_farmer_order ON refunds (farmer_order_id);