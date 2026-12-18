-- ============================================================================
-- MIGRATION V7: PRODUCT COLOR GALLERIES, IMAGE SOURCE PROVENANCE & SKU SNAPSHOTS
-- Database: mobile_store_db (PostgreSQL 15+ / 17)
-- Muc dich:
--   1. Bo sung source_url tren products va color_label + source_page_url tren
--      product_images de ho tro:
--      - Moi san pham co nhieu anh goc chup & chi tiet co thu tu (display_order, is_primary).
--      - Cac SKU cung model + cung mau (khac dung luong) dung chung bo anh mau tuong ung.
--      - Luu URL trang nguon thuc te de doi chieu du lieu khi can.
--   2. Bo sung sku_code_snapshot, variant_attributes_snapshot, thumbnail_url_snapshot
--      tren order_items nham bao toan day du phien ban (mau sac, dung luong...)
--      tai thoi diem dat hang khi danh muc hoac SKU thay doi ve sau.
-- ============================================================================

BEGIN;

-- 1. Bo sung source_url cho bang products
ALTER TABLE products
    ADD COLUMN IF NOT EXISTS source_url VARCHAR(600);

-- 2. Bo sung color_label va source_page_url cho bang product_images
ALTER TABLE product_images
    ADD COLUMN IF NOT EXISTS color_label VARCHAR(100),
    ADD COLUMN IF NOT EXISTS source_page_url VARCHAR(600);

CREATE INDEX IF NOT EXISTS idx_product_images_product_color
    ON product_images (product_id, color_label, display_order);

-- 3. Bo sung cac cot snapshot phien ban tren bang order_items
ALTER TABLE order_items
    ADD COLUMN IF NOT EXISTS sku_code_snapshot VARCHAR(80),
    ADD COLUMN IF NOT EXISTS variant_attributes_snapshot JSONB NOT NULL DEFAULT '{}'::jsonb,
    ADD COLUMN IF NOT EXISTS thumbnail_url_snapshot VARCHAR(500);

-- Backfill du lieu snapshot cho cac don hang da co
UPDATE order_items oi
SET
    sku_code_snapshot = COALESCE(oi.sku_code_snapshot, s.sku_code),
    variant_attributes_snapshot = CASE
        WHEN oi.variant_attributes_snapshot IS NULL OR oi.variant_attributes_snapshot = '{}'::jsonb
            THEN COALESCE(s.variant_attributes, '{}'::jsonb)
        ELSE oi.variant_attributes_snapshot
    END,
    thumbnail_url_snapshot = COALESCE(oi.thumbnail_url_snapshot, s.thumbnail_url, p.thumbnail_url)
FROM product_skus s
JOIN products p ON p.id = s.product_id
WHERE oi.sku_id = s.id;

COMMIT;
