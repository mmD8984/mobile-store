-- ============================================================================
-- MIGRATION V9: PRODUCT HIGHLIGHTS FOR COMMERCIAL PRODUCT DETAIL PRESENTATION
-- Database: mobile_store_db (PostgreSQL 15+ / 17)
-- Muc dich:
--   Bo sung cot highlights (JSONB array cac y diem nhan ngan gon, co gia tri
--   thuc te voi khach hang) tren bang products de hien thi khu vuc
--   "Dac diem noi bat" tach biet ro rang voi "Mo ta san pham" va
--   "Thong so ky thuat".
-- ============================================================================

BEGIN;

ALTER TABLE products
    ADD COLUMN IF NOT EXISTS highlights JSONB NOT NULL DEFAULT '[]'::jsonb;

COMMIT;
