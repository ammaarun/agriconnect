-- Phase CLY-2: Track image storage provider and external storage key (Cloudinary public_id or local filename).
-- Existing local product_images rows retain storage_provider = 'LOCAL' and untouched /api/product-images/... URLs.

ALTER TABLE product_images
    ADD COLUMN IF NOT EXISTS storage_provider VARCHAR(32) NOT NULL DEFAULT 'LOCAL',
    ADD COLUMN IF NOT EXISTS storage_key VARCHAR(255) NULL;
