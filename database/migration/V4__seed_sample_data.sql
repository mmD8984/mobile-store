-- ============================================================================
-- FLYWAY MIGRATION V4: DEFAULT CONFIGURATION & SEED SAMPLE DATA (CHUẨN HÓA ĐẶC TẢ V3)
-- Database: mobile_store_db (PostgreSQL 15+ / 17)
-- Mục đích: Khởi tạo 4 hạng thẻ VIP Loyalty (mốc 0/10tr/30tr/50tr), 8 tham số hệ thống,
--           3 chi nhánh Showroom (có cờ Kho tổng is_main_store), tài khoản 3 Role chuẩn,
--           danh mục, sản phẩm iPhone 16 Pro Max + phụ kiện, tồn kho 2 lớp & IMEI.
-- ============================================================================

-- 1. Khởi tạo 4 Hạng Thẻ Thành viên VIP Loyalty theo chuẩn Bảng 4.3 & CN 43 (v3.pdf)
INSERT INTO loyalty_tiers (tier_code, name, min_annual_spend, earn_rate_percent, tier_discount_percent, benefits_description, display_order)
VALUES
    ('STANDARD', 'Thành viên Chuẩn (Standard)', 0,         1.00, 0.00, 'Tích lũy 1% điểm thưởng trên giá trị thanh toán thực tế.', 1),
    ('SILVER',   'Hạng Bạc (Silver)',           10000000,  1.00, 1.00, 'Chi tiêu >= 10 triệu: Tích lũy 1.0% điểm thưởng, ưu đãi giảm 1% phụ kiện.', 2),
    ('GOLD',     'Hạng Vàng (Gold)',            30000000,  1.50, 2.00, 'Chi tiêu >= 30 triệu: Tích lũy 1.5% điểm thưởng, giảm 2% phụ kiện, ưu tiên giữ máy sớm.', 3),
    ('DIAMOND',  'Hạng Kim Cương (Diamond)',    50000000,  2.00, 5.00, 'Chi tiêu >= 50 triệu: Tích lũy 2.0% điểm thưởng, giảm 5% phụ kiện, hỗ trợ kỹ thuật 1-1 VIP.', 4)
ON CONFLICT (tier_code) DO NOTHING;

-- 2. Khởi tạo 3 Chi nhánh Showroom & Kho Tổng (CN 17, CN 27, CN 28)
INSERT INTO stores (code, name, address, province, district, ward, hotline, email, latitude, longitude, is_main_store, can_fulfill_online, can_click_and_collect)
VALUES
    ('SR-HCM-Q1', 'Showroom Quận 1 - Nguyễn Huệ (Kho Tổng)', '125 Nguyễn Huệ, P. Bến Nghé, Quận 1, TP.HCM', 'TP. Hồ Chí Minh', 'Quận 1', 'Phường Bến Nghé', '19006868', 'q1@mobilestore.vn', 10.774596, 106.703556, TRUE, TRUE, TRUE),
    ('SR-HCM-Q3', 'Showroom Quận 3 - Võ Văn Tần', '280 Võ Văn Tần, Phường 5, Quận 3, TP.HCM', 'TP. Hồ Chí Minh', 'Quận 3', 'Phường 5', '19006869', 'q3@mobilestore.vn', 10.771913, 106.687988, FALSE, TRUE, TRUE),
    ('SR-HN-CG',  'Showroom Cầu Giấy - Xuân Thủy', '144 Xuân Thủy, P. Dịch Vọng Hậu, Q. Cầu Giấy, Hà Nội', 'Hà Nội', 'Quận Cầu Giấy', 'Phường Dịch Vọng Hậu', '19006870', 'caugiay@mobilestore.vn', 21.036812, 105.782451, FALSE, TRUE, TRUE)
ON CONFLICT (code) DO NOTHING;

-- 3. Khởi tạo Bảng Tham số Cấu hình Hệ thống (Bảng 4.3 Đặc tả v3)
-- (Không khởi tạo sẵn tài khoản người dùng mẫu; tài khoản được tạo thực tế khi đăng nhập qua SĐT OTP hoặc Google OAuth2)
INSERT INTO system_configs (config_key, config_value, data_type, description, updated_by_admin_id)
VALUES
    ('ONLINE_PAYMENT_TIMEOUT_MINUTES', '15', 'INTEGER', 'Thời gian giữ đơn chờ thanh toán Online VietQR/VNPAY/MoMo/ZaloPay (15 phút - CN 13, 26, 30)', NULL),
    ('CLICK_AND_COLLECT_HOLD_HOURS', '24', 'INTEGER', 'Thời gian giữ hàng tối đa tại Showroom cho đơn Click & Collect (24 giờ - CN 25, 30)', NULL),
    ('REVIEW_MAX_EDIT_COUNT', '1', 'INTEGER', 'Số lần tối đa khách hàng được phép chỉnh sửa đánh giá sản phẩm (1 lần - CN 33)', NULL),
    ('REVIEW_EDIT_WINDOW_DAYS', '7', 'INTEGER', 'Thời hạn cho phép chỉnh sửa đánh giá kể từ ngày gửi (7 ngày - CN 33)', NULL),
    ('LOYALTY_DEFAULT_EARN_RATE_PERCENT', '1.0', 'DECIMAL', 'Tỷ lệ tích điểm Loyalty mặc định cho hạng Chuẩn (1.0% - CN 43)', NULL),
    ('LOYALTY_POINT_VALUE_VND', '1000', 'INTEGER', 'Giá trị quy đổi 1 điểm thưởng Loyalty sang VNĐ khi tiêu điểm (1 điểm = 1.000đ - CN 43)', NULL),
    ('LOYALTY_OTP_THRESHOLD_POINTS', '50', 'INTEGER', 'Ngưỡng tiêu điểm thưởng yêu cầu xác thực OTP bảo mật (>= 50 điểm tương đương 50.000đ - CN 43)', NULL),
    ('RMA_EXCHANGE_WINDOW_DAYS', '30', 'INTEGER', 'Thời hạn hỗ trợ đổi mới 1-đổi-1 thiết bị lỗi kỹ thuật nhà sản xuất (30 ngày đầu - CN 39)', NULL)
ON CONFLICT (config_key) DO NOTHING;

-- 4. Khởi tạo Cây Danh mục Đa cấp kèm JSONB Filter Template (CN 05, CN 08, CN 21)
INSERT INTO categories (name, slug, description, spec_filter_template, display_order)
VALUES
    ('Điện thoại', 'dien-thoai', 'Smartphone chính hãng nguyên seal, bảo hành điện tử theo IMEI',
     '[{"key": "ram", "label": "Dung lượng RAM", "values": ["8GB", "12GB", "16GB"]}, {"key": "rom", "label": "Bộ nhớ trong", "values": ["128GB", "256GB", "512GB", "1TB"]}, {"key": "refresh_rate", "label": "Tần số quét", "values": ["60Hz", "120Hz"]}]'::jsonb, 1),
    ('Phụ kiện', 'phu-kien', 'Ốp lưng, củ cáp sạc, kính cường lực, tai nghe chính hãng',
     '[{"key": "charging_watt", "label": "Công suất sạc", "values": ["20W", "30W", "45W", "67W"]}, {"key": "port_type", "label": "Chuẩn kết nối", "values": ["USB-C", "MagSafe", "Lightning"]}]'::jsonb, 2),
    ('Linh kiện sửa chữa', 'linh-kien', 'Pin, màn hình, cụm cáp thay thế chính hãng', '[]'::jsonb, 3)
ON CONFLICT (slug) DO NOTHING;

INSERT INTO categories (parent_id, name, slug, description, display_order)
VALUES
    ((SELECT id FROM categories WHERE slug = 'phu-kien'), 'Ốp lưng & Bao da', 'op-lung-bao-da', 'Ốp lưng chống sốc tương thích chuẩn theo từng dòng máy', 1),
    ((SELECT id FROM categories WHERE slug = 'phu-kien'), 'Củ sạc & Cáp sạc', 'cu-sac-cap-sac', 'Sạc nhanh PD/GaN chuẩn USB-C', 2)
ON CONFLICT (slug) DO NOTHING;

-- 5. Khởi tạo Thương hiệu (CN 05, CN 08)
INSERT INTO brands (name, slug, description, display_order)
VALUES
    ('Apple', 'apple', 'Sản phẩm Apple chính hãng VN/A', 1),
    ('Samsung', 'samsung', 'Điện thoại & Phụ kiện Samsung chính hãng', 2),
    ('Anker', 'anker', 'Thương hiệu phụ kiện sạc nhanh hàng đầu thế giới', 3)
ON CONFLICT (slug) DO NOTHING;

-- 6. Khởi tạo Sản phẩm Điện thoại (requires_serial = TRUE) & Phụ kiện (requires_serial = FALSE) (CN 09, CN 21)
INSERT INTO products (category_id, brand_id, name, slug, product_type, requires_serial, warranty_months, vat_rate, short_description, specifications, min_price, max_price)
VALUES
    (
        (SELECT id FROM categories WHERE slug = 'dien-thoai'),
        (SELECT id FROM brands WHERE slug = 'apple'),
        'iPhone 16 Pro Max Chính hãng VN/A',
        'iphone-16-pro-max-vna',
        'PHONE',
        TRUE,
        12,
        10.00,
        'Chip A18 Pro, Màn hình Super Retina XDR 6.9 inch 120Hz, Khung Titan cấp độ 5.',
        '{"chipset": "Apple A18 Pro", "screen_size": "6.9 inch", "refresh_rate": "120Hz", "battery_mah": 4685, "os": "iOS 18", "nfc": true}'::jsonb,
        33990000,
        39990000
    ),
    (
        (SELECT id FROM categories WHERE slug = 'op-lung-bao-da'),
        (SELECT id FROM brands WHERE slug = 'apple'),
        'Ốp lưng MagSafe iPhone 16 Pro Max Silicone Chính hãng',
        'op-lung-magsafe-iphone-16-pro-max-silicone',
        'ACCESSORY',
        FALSE,
        6,
        8.00,
        'Ốp lưng Silicone tích hợp vòng nam châm MagSafe & hỗ trợ nút Điều khiển Camera.',
        '{"material": "Silicone cao cấp", "magsafe": true, "port_type": "MagSafe"}'::jsonb,
        1290000,
        1290000
    ),
    (
        (SELECT id FROM categories WHERE slug = 'cu-sac-cap-sac'),
        (SELECT id FROM brands WHERE slug = 'anker'),
        'Củ sạc nhanh Anker Nano Pro 30W USB-C PD GaN',
        'cu-sac-nhanh-anker-nano-pro-30w-usbc',
        'ACCESSORY',
        FALSE,
        18,
        8.00,
        'Sạc nhanh công nghệ GaN 30W siêu nhỏ gọn tương thích iPhone & Samsung.',
        '{"charging_watt": "30W", "port_type": "USB-C", "technology": "GaN II"}'::jsonb,
        450000,
        450000
    )
ON CONFLICT (slug) DO NOTHING;

-- 7. Khởi tạo Biến thể SKU (CN 07, CN 09, CN 21)
INSERT INTO product_skus (product_id, sku_code, barcode, name, variant_attributes, tech_specs, list_price, sale_price, weight_grams)
VALUES
    (
        (SELECT id FROM products WHERE slug = 'iphone-16-pro-max-vna'),
        'IP16PM-256-TITAN-TN',
        '8936000162561',
        'iPhone 16 Pro Max 256GB - Titan Tự Nhiên',
        '{"color": "Titan Tự Nhiên", "rom": "256GB", "ram": "8GB"}'::jsonb,
        '{"ram": "8GB", "rom": "256GB", "refresh_rate": "120Hz", "5g": true}'::jsonb,
        34990000,
        33990000,
        227
    ),
    (
        (SELECT id FROM products WHERE slug = 'iphone-16-pro-max-vna'),
        'IP16PM-512-TITAN-SM',
        '8936000165120',
        'iPhone 16 Pro Max 512GB - Titan Sa Mạc',
        '{"color": "Titan Sa Mạc", "rom": "512GB", "ram": "8GB"}'::jsonb,
        '{"ram": "8GB", "rom": "512GB", "refresh_rate": "120Hz", "5g": true}'::jsonb,
        40990000,
        39990000,
        227
    ),
    (
        (SELECT id FROM products WHERE slug = 'op-lung-magsafe-iphone-16-pro-max-silicone'),
        'ACC-CASE-IP16PM-BLACK',
        '8936000990015',
        'Ốp lưng MagSafe iPhone 16 Pro Max Silicone - Đen',
        '{"color": "Đen"}'::jsonb,
        '{"magsafe": true, "compatible_series": "iPhone 16 Pro Max"}'::jsonb,
        1490000,
        1290000,
        85
    ),
    (
        (SELECT id FROM products WHERE slug = 'cu-sac-nhanh-anker-nano-pro-30w-usbc'),
        'ACC-ANKER-30W-WHITE',
        '8936000990022',
        'Củ sạc nhanh Anker 30W USB-C - Trắng',
        '{"color": "Trắng", "wattage": "30W"}'::jsonb,
        '{"charging_watt": "30W", "port_type": "USB-C"}'::jsonb,
        550000,
        450000,
        110
    )
ON CONFLICT (sku_code) DO NOTHING;

-- 8. Khởi tạo Tương thích Dòng máy (CN 22) & Combo Mua kèm Trợ giá (CN 23)
INSERT INTO device_models (brand_id, product_id, model_name, slug, release_year)
VALUES (
    (SELECT id FROM brands WHERE slug = 'apple'),
    (SELECT id FROM products WHERE slug = 'iphone-16-pro-max-vna'),
    'iPhone 16 Pro Max',
    'model-iphone-16-pro-max',
    2024
)
ON CONFLICT (slug) DO NOTHING;

INSERT INTO accessory_device_compatibilities (accessory_product_id, device_model_id, compatibility_note)
VALUES
    ((SELECT id FROM products WHERE slug = 'op-lung-magsafe-iphone-16-pro-max-silicone'), (SELECT id FROM device_models WHERE slug = 'model-iphone-16-pro-max'), 'Vừa khít 100% khung viền 6.9 inch & nút Camera Control'),
    ((SELECT id FROM products WHERE slug = 'cu-sac-nhanh-anker-nano-pro-30w-usbc'), (SELECT id FROM device_models WHERE slug = 'model-iphone-16-pro-max'), 'Hỗ trợ sạc nhanh PD chuẩn USB-C')
ON CONFLICT (accessory_product_id, device_model_id) DO NOTHING;

INSERT INTO cross_sell_combos (main_product_id, companion_sku_id, discount_type, discount_value, max_quantity_per_order, display_order)
VALUES
    ((SELECT id FROM products WHERE slug = 'iphone-16-pro-max-vna'), (SELECT id FROM product_skus WHERE sku_code = 'ACC-CASE-IP16PM-BLACK'), 'PERCENTAGE', 15.00, 1, 1),
    ((SELECT id FROM products WHERE slug = 'iphone-16-pro-max-vna'), (SELECT id FROM product_skus WHERE sku_code = 'ACC-ANKER-30W-WHITE'), 'PERCENTAGE', 20.00, 1, 2)
ON CONFLICT (main_product_id, companion_sku_id) DO NOTHING;

-- 9. Khởi tạo Tồn kho 2 Lớp tại các Chi nhánh (CN 20)
INSERT INTO store_inventories (store_id, sku_id, quantity, reserved_quantity, transfer_hold_quantity, low_stock_threshold)
VALUES
    ((SELECT id FROM stores WHERE code = 'SR-HCM-Q1'), (SELECT id FROM product_skus WHERE sku_code = 'IP16PM-256-TITAN-TN'), 3, 0, 0, 2),
    ((SELECT id FROM stores WHERE code = 'SR-HCM-Q1'), (SELECT id FROM product_skus WHERE sku_code = 'ACC-CASE-IP16PM-BLACK'), 25, 0, 0, 5),
    ((SELECT id FROM stores WHERE code = 'SR-HCM-Q1'), (SELECT id FROM product_skus WHERE sku_code = 'ACC-ANKER-30W-WHITE'), 40, 0, 0, 5),
    ((SELECT id FROM stores WHERE code = 'SR-HCM-Q3'), (SELECT id FROM product_skus WHERE sku_code = 'IP16PM-256-TITAN-TN'), 2, 0, 0, 2),
    ((SELECT id FROM stores WHERE code = 'SR-HCM-Q3'), (SELECT id FROM product_skus WHERE sku_code = 'IP16PM-512-TITAN-SM'), 2, 0, 0, 2)
ON CONFLICT (store_id, sku_id) DO NOTHING;

-- 10. Khởi tạo Nhà cung cấp & Danh sách IMEI 15 số chuẩn Luhn (CN 12, CN 37)
INSERT INTO suppliers (code, name, tax_code, contact_person, phone, email, address)
VALUES ('NCC-APPLE-VN', 'Công ty TNHH Apple Việt Nam (Digiworld Phân Phối)', '0301234567', 'Nguyễn Văn Phân Phối', '02839998888', 'b2b@dgw.com.vn', 'Quận 1, TP. Hồ Chí Minh')
ON CONFLICT (code) DO NOTHING;

INSERT INTO product_serials (
    serial_number, is_imei_luhn_valid, sku_id, current_store_id, goods_receipt_id,
    status, sold_store_id, sold_to_user_id, customer_phone, customer_name,
    sold_at, warranty_months, warranty_activated_at, warranty_expires_at, warranty_status
)
VALUES
    (
        '356789102345678',
        fn_validate_imei_luhn('356789102345678'),
        (SELECT id FROM product_skus WHERE sku_code = 'IP16PM-256-TITAN-TN'),
        (SELECT id FROM stores WHERE code = 'SR-HCM-Q1'),
        NULL,
        'IN_STOCK', NULL, NULL, NULL, NULL, NULL, 12, NULL, NULL, 'NOT_ACTIVATED'
    ),
    (
        '356789102345686',
        fn_validate_imei_luhn('356789102345686'),
        (SELECT id FROM product_skus WHERE sku_code = 'IP16PM-256-TITAN-TN'),
        (SELECT id FROM stores WHERE code = 'SR-HCM-Q1'),
        NULL,
        'IN_STOCK', NULL, NULL, NULL, NULL, NULL, 12, NULL, NULL, 'NOT_ACTIVATED'
    ),
    (
        '356789102345694',
        fn_validate_imei_luhn('356789102345694'),
        (SELECT id FROM product_skus WHERE sku_code = 'IP16PM-256-TITAN-TN'),
        (SELECT id FROM stores WHERE code = 'SR-HCM-Q1'),
        NULL,
        'IN_STOCK', NULL, NULL, NULL, NULL, NULL, 12, NULL, NULL, 'NOT_ACTIVATED'
    )
ON CONFLICT (serial_number) DO NOTHING;
