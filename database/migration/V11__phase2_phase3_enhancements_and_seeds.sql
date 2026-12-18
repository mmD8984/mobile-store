-- ============================================================================
-- FLYWAY MIGRATION V11: PHASE 2 & PHASE 3 ENHANCEMENTS, INDEXES & SEED DATA
-- Database: mobile_store_db (PostgreSQL 15+ / 17)
-- Muc dich:
--   1. Bo sung pickup_code cho don Click & Collect (CN 25) va reported_reasons
--      cho danh gia san pham (CN 31, CN 34).
--   2. Noi rang buoc edit_count cua product_reviews (>= 0) de cho phep Admin
--      cau hinh linh hoat REVIEW_MAX_EDIT_COUNT trong system_configs (CN 33).
--   3. Bo sung chi muc phuc vu loc, sap xep va phan trang Catalog tren SQL (Muc 2.4).
--   4. Hoan thien spec_filter_template JSONB cho toan bo danh muc (CN 21).
--   5. Khoi tao an toan du lieu mau Voucher & chien dich Flash Sale (CN 40).
-- ============================================================================

BEGIN;

-- 1. Bo sung cot ma nhan hang tai quay cho Click & Collect (CN 25)
ALTER TABLE orders
    ADD COLUMN IF NOT EXISTS pickup_code VARCHAR(16);

CREATE INDEX IF NOT EXISTS idx_orders_pickup_code
    ON orders (pickup_code)
    WHERE pickup_code IS NOT NULL;

-- 2. Cap nhat rang buoc edit_count (>= 0) va luu chi tiet bao cao vi pham tren product_reviews (CN 31, 33, 34)
ALTER TABLE product_reviews
    DROP CONSTRAINT IF EXISTS product_reviews_edit_count_check;

ALTER TABLE product_reviews
    DROP CONSTRAINT IF EXISTS chk_review_edit_count_non_negative;

ALTER TABLE product_reviews
    ADD CONSTRAINT chk_review_edit_count_non_negative CHECK (edit_count >= 0);

ALTER TABLE product_reviews
    ADD COLUMN IF NOT EXISTS reported_reasons JSONB NOT NULL DEFAULT '[]'::jsonb;

-- 3. Bo sung chi muc phuc vu loc & sap xep Catalog truc tiep tren PostgreSQL (Muc 2.4)
CREATE INDEX IF NOT EXISTS idx_products_active_created
    ON products (is_active, created_at DESC, id DESC);

CREATE INDEX IF NOT EXISTS idx_products_active_rating
    ON products (is_active, rating_avg DESC, rating_count DESC, id ASC);

CREATE INDEX IF NOT EXISTS idx_products_active_id
    ON products (is_active, id ASC);

-- 4. Bo sung tham so he thong cho Kiem duyet Danh gia & Phi van chuyen co ban (ON CONFLICT DO NOTHING)
INSERT INTO system_configs (config_key, config_value, data_type, description, updated_by_admin_id)
VALUES
    ('REVIEW_REQUIRE_MODERATION', 'false', 'BOOLEAN', 'Bat/tat che do dua danh gia moi vao hang doi PENDING cho Admin duyet (CN 32, CN 34)', NULL),
    ('FREE_SHIPPING_THRESHOLD_VND', '10000000', 'DECIMAL', 'Nguong gia tri don hang duoc mien phi van chuyen tieu chuan (CN 11, CN 41)', NULL)
ON CONFLICT (config_key) DO NOTHING;

-- 5. Hoan thien spec_filter_template JSONB dong bo 100% voi du lieu tech_specs thuc te (CN 21)
UPDATE categories
SET spec_filter_template = '[
  {"key": "ram", "label": "Dung lượng RAM", "values": ["4GB", "6GB", "8GB", "12GB", "16GB"]},
  {"key": "rom", "label": "Bộ nhớ trong", "values": ["64GB", "128GB", "256GB", "512GB", "1TB"]},
  {"key": "refresh_rate", "label": "Tần số quét", "values": ["60Hz", "90Hz", "120Hz"]},
  {"key": "5g", "label": "Hỗ trợ 5G", "values": [true, false]}
]'::jsonb
WHERE slug = 'dien-thoai';

UPDATE categories
SET spec_filter_template = '[
  {"key": "charging_watt", "label": "Công suất sạc", "values": ["15W", "20W", "25W", "30W", "45W", "65W", "67W", "100W"]},
  {"key": "port_type", "label": "Chuẩn kết nối", "values": ["USB-C", "USB-C to USB-C", "USB-C to Lightning"]},
  {"key": "magsafe", "label": "Tương thích MagSafe", "values": [true, false]}
]'::jsonb
WHERE slug = 'phu-kien';

UPDATE categories
SET spec_filter_template = '[
  {"key": "capacity_mah", "label": "Dung lượng pin (mAh)", "values": [3650, 4323, 5000]},
  {"key": "refresh_rate", "label": "Tần số quét màn hình", "values": ["120Hz"]}
]'::jsonb
WHERE slug = 'linh-kien';

UPDATE categories
SET spec_filter_template = '[
  {"key": "magsafe", "label": "Hỗ trợ sạc từ tính MagSafe", "values": [true, false]}
]'::jsonb
WHERE slug = 'op-lung-bao-da' AND (spec_filter_template IS NULL OR spec_filter_template = '[]'::jsonb);

UPDATE categories
SET spec_filter_template = '[
  {"key": "charging_watt", "label": "Công suất sạc tối đa", "values": ["20W", "25W", "30W", "45W", "65W", "67W"]},
  {"key": "port_type", "label": "Cổng sạc ra", "values": ["USB-C"]}
]'::jsonb
WHERE slug = 'cu-sac-cap-sac' AND (spec_filter_template IS NULL OR spec_filter_template = '[]'::jsonb);

-- 6. Khoi tao du lieu mau Voucher khuyen mai (CN 40) - khong ghi de neu da co
INSERT INTO vouchers (
    code, name, description, discount_type, discount_value, max_discount_amount,
    min_order_amount, total_quota, used_count, usage_limit_per_user, start_at, end_at, is_active
)
VALUES
    ('WELCOME200K', 'Ưu đãi Khách hàng mới 200K', 'Giảm trực tiếp 200.000đ cho đơn hàng điện thoại và phụ kiện từ 5.000.000đ.',
     'FIXED_AMOUNT', 200000.00, NULL, 5000000.00, 200, 0, 1,
     CURRENT_TIMESTAMP - INTERVAL '7 days', CURRENT_TIMESTAMP + INTERVAL '180 days', TRUE),
    ('GIAM5PT', 'Ưu đãi Giảm 5% Toàn sàn (Tối đa 500K)', 'Giảm 5% tối đa 500.000đ cho đơn hàng từ 3.000.000đ.',
     'PERCENTAGE', 5.00, 500000.00, 3000000.00, 300, 0, 2,
     CURRENT_TIMESTAMP - INTERVAL '7 days', CURRENT_TIMESTAMP + INTERVAL '180 days', TRUE),
    ('PHUKIEN10', 'Giảm 10% Đơn Phụ kiện Chính hãng', 'Giảm 10% tối đa 150.000đ cho đơn từ 500.000đ.',
     'PERCENTAGE', 10.00, 150000.00, 500000.00, 500, 0, 3,
     CURRENT_TIMESTAMP - INTERVAL '7 days', CURRENT_TIMESTAMP + INTERVAL '180 days', TRUE),
    ('FLAGSHIP1TR', 'Trợ giá Flagship Cao cấp 1 Triệu', 'Giảm ngay 1.000.000đ cho đơn hàng Flagship từ 25.000.000đ.',
     'FIXED_AMOUNT', 1000000.00, NULL, 25000000.00, 100, 0, 1,
     CURRENT_TIMESTAMP - INTERVAL '7 days', CURRENT_TIMESTAMP + INTERVAL '180 days', TRUE)
ON CONFLICT (code) DO NOTHING;

-- 7. Khoi tao Chien dich Flash Sale Gio Vang mau (CN 40) neu chua co chien dich nao
INSERT INTO flash_sale_campaigns (name, banner_url, start_at, end_at, status)
SELECT
    'Tuần Lễ Công Nghệ - Giờ Vàng Giá Sốc',
    '/images/products/iphone-16-pro-max-vna/01-titan-den.png',
    CURRENT_TIMESTAMP - INTERVAL '2 hours',
    CURRENT_TIMESTAMP + INTERVAL '30 days',
    'ACTIVE'
WHERE NOT EXISTS (SELECT 1 FROM flash_sale_campaigns);

INSERT INTO flash_sale_items (campaign_id, sku_id, flash_sale_price, quota_quantity, sold_quantity, max_per_customer)
SELECT
    c.id,
    s.id,
    v.flash_price,
    v.quota_qty,
    0,
    v.max_per_cust
FROM (
    SELECT id FROM flash_sale_campaigns WHERE status = 'ACTIVE' ORDER BY id ASC LIMIT 1
) c
JOIN (
    VALUES
        ('IP16PM-256-TITAN-TN', 32490000.00, 10, 1),
        ('IP15-128-BLUE',       15990000.00, 12, 1),
        ('SS-S25-512-XNV',      22490000.00, 10, 1),
        ('SS-S24FE-128-XDG',    12490000.00, 10, 1),
        ('XM-14TP-512-DEN',     15490000.00, 10, 1),
        ('RM-N13P-256-DEN',      6890000.00, 15, 2),
        ('ACC-CASE-IP16PM-BLACK', 990000.00, 30, 2),
        ('ACC-ANKER-30W-WHITE',   360000.00, 40, 2)
) AS v(sku_code, flash_price, quota_qty, max_per_cust) ON TRUE
JOIN product_skus s ON s.sku_code = v.sku_code AND s.sale_price > v.flash_price
ON CONFLICT (campaign_id, sku_id) DO NOTHING;

COMMIT;
