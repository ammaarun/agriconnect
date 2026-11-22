-- V2: addresses, categories, products, product_images

CREATE TABLE addresses (
    id             UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id        UUID         NOT NULL,
    label          VARCHAR(50),
    recipient_name VARCHAR(150) NOT NULL,
    phone          VARCHAR(20)  NOT NULL,
    address_line1  VARCHAR(255) NOT NULL,
    address_line2  VARCHAR(255),
    city           VARCHAR(100) NOT NULL,
    district       VARCHAR(100),
    state          VARCHAR(100) NOT NULL,
    pincode        VARCHAR(10)  NOT NULL,
    is_default     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT fk_addresses_user
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

CREATE INDEX idx_addresses_user ON addresses (user_id);

-- A user can have at most one default address
CREATE UNIQUE INDEX uq_addresses_one_default_per_user
    ON addresses (user_id) WHERE is_default;

CREATE TABLE categories (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    name        VARCHAR(100) NOT NULL UNIQUE,
    slug        VARCHAR(120) NOT NULL UNIQUE,
    description VARCHAR(500),
    image_url   VARCHAR(500),
    is_active   BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE products (
    id                 UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    farmer_id          UUID          NOT NULL,
    category_id        UUID          NOT NULL,
    name               VARCHAR(200)  NOT NULL,
    description        TEXT,
    price              NUMERIC(10,2) NOT NULL,
    unit               VARCHAR(20)   NOT NULL,
    available_quantity NUMERIC(10,2) NOT NULL DEFAULT 0,
    harvest_date       DATE,
    expiry_date        DATE,
    farming_type       VARCHAR(20)   NOT NULL DEFAULT 'CONVENTIONAL',
    organic_verified   BOOLEAN       NOT NULL DEFAULT FALSE,
    location           VARCHAR(255),
    approval_status    VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    rejection_reason   VARCHAR(500),
    is_active          BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT fk_products_farmer
        FOREIGN KEY (farmer_id) REFERENCES farmer_profiles (id),
    CONSTRAINT fk_products_category
        FOREIGN KEY (category_id) REFERENCES categories (id),
    CONSTRAINT chk_products_price    CHECK (price > 0),
    CONSTRAINT chk_products_quantity CHECK (available_quantity >= 0),
    CONSTRAINT chk_products_unit
        CHECK (unit IN ('KG', 'GRAM', 'LITRE', 'PACKET', 'PIECE')),
    CONSTRAINT chk_products_farming_type
        CHECK (farming_type IN ('ORGANIC', 'CONVENTIONAL')),
    CONSTRAINT chk_products_approval
        CHECK (approval_status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT chk_products_dates
        CHECK (expiry_date IS NULL OR harvest_date IS NULL OR expiry_date >= harvest_date)
);

CREATE INDEX idx_products_farmer   ON products (farmer_id);
CREATE INDEX idx_products_category ON products (category_id);
CREATE INDEX idx_products_listing  ON products (approval_status, is_active);

CREATE TABLE product_images (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    product_id  UUID         NOT NULL,
    image_url   VARCHAR(500) NOT NULL,
    is_primary  BOOLEAN      NOT NULL DEFAULT FALSE,
    sort_order  INTEGER      NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT fk_product_images_product
        FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE CASCADE
);

CREATE INDEX idx_product_images_product ON product_images (product_id);

-- Only one primary image per product
CREATE UNIQUE INDEX uq_product_images_one_primary
    ON product_images (product_id) WHERE is_primary;