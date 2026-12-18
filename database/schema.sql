-- ============================================================================
-- FLYWAY MIGRATION V1: EXTENSIONS & CORE UTILITY FUNCTIONS
-- Database: mobile_store_db (PostgreSQL 15+ / 17)
-- Mục đích: Cài đặt extensions và các hàm tính khoảng cách địa lý Haversine,
--           kiểm tra mã IMEI 15 số theo thuật toán Luhn và cập nhật updated_at.
-- ============================================================================

-- 1. Kích hoạt các PostgreSQL Extensions cần thiết
CREATE EXTENSION IF NOT EXISTS "pgcrypto";
CREATE EXTENSION IF NOT EXISTS "unaccent";
CREATE EXTENSION IF NOT EXISTS "pg_trgm";

-- 2. Trigger function tự động cập nhật cột updated_at khi bản ghi thay đổi
CREATE OR REPLACE FUNCTION fn_trigger_set_updated_at()
RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_at = CURRENT_TIMESTAMP;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- 3. Hàm tính khoảng cách địa lý Haversine (đơn vị: km)
-- Phục vụ: CN 11 (Tìm 1 kho gần nhất đủ hàng), CN 25 (Click & Collect), CN 27, CN 28 (Tìm shop gần nhất còn hàng)
CREATE OR REPLACE FUNCTION fn_haversine_distance_km(
    lat1 DOUBLE PRECISION,
    lon1 DOUBLE PRECISION,
    lat2 DOUBLE PRECISION,
    lon2 DOUBLE PRECISION
)
RETURNS DOUBLE PRECISION
LANGUAGE sql
IMMUTABLE
PARALLEL SAFE
AS $$
    SELECT 2 * 6371.0 * ASIN(
        SQRT(
            POWER(SIN(RADIANS(lat2 - lat1) / 2), 2) +
            COS(RADIANS(lat1)) * COS(RADIANS(lat2)) *
            POWER(SIN(RADIANS(lon2 - lon1) / 2), 2)
        )
    );
$$;

-- 4. Hàm kiểm tra định dạng 15 chữ số IMEI hợp lệ theo thuật toán Luhn
-- Phục vụ: CN 04 (Validation), CN 12 (Tra cứu bảo hành), CN 37 (Nhập kho quét IMEI)
CREATE OR REPLACE FUNCTION fn_validate_imei_luhn(p_imei VARCHAR)
RETURNS BOOLEAN
LANGUAGE plpgsql
IMMUTABLE
AS $$
DECLARE
    v_sum INT := 0;
    v_digit INT;
    v_i INT;
BEGIN
    -- Mã IMEI tiêu chuẩn bắt buộc gồm đúng 15 chữ số
    IF p_imei IS NULL OR p_imei !~ '^[0-9]{15}$' THEN
        RETURN FALSE;
    END IF;

    FOR v_i IN 1..15 LOOP
        v_digit := SUBSTRING(p_imei FROM v_i FOR 1)::INT;
        IF (v_i % 2) = 0 THEN
            v_digit := v_digit * 2;
            IF v_digit > 9 THEN
                v_digit := v_digit - 9;
            END IF;
        END IF;
        v_sum := v_sum + v_digit;
    END LOOP;

    RETURN (v_sum % 10) = 0;
END;
$$;


-- ============================================================================
-- FLYWAY MIGRATION V2: CORE TABLES, CONSTRAINTS & INDEXES (45 BẢNG)
-- Database: mobile_store_db (PostgreSQL 15+ / 17)
-- Bao phủ đầy đủ 44 Chức năng qua 3 Giai đoạn phát triển (Chuẩn hóa theo Đặc tả v3)
-- ============================================================================

-- ============================================================================
-- PHÂN HỆ 1: MẠNG LƯỚI CỬA HÀNG, ĐỊA LÝ & HẠNG THẺ LOYALTY (CN 17, CN 27, CN 43, CN 44)
-- ============================================================================

-- 1.1. Bảng Cửa hàng / Chi nhánh Showroom & Kho Tổng (CN 17, CN 27, CN 28)
CREATE TABLE stores (
    id                      BIGSERIAL PRIMARY KEY,
    code                    VARCHAR(30) NOT NULL UNIQUE,
    name                    VARCHAR(150) NOT NULL,
    address                 VARCHAR(300) NOT NULL,
    province                VARCHAR(100) NOT NULL,
    district                VARCHAR(100) NOT NULL,
    ward                    VARCHAR(100),
    hotline                 VARCHAR(20) NOT NULL,
    email                   VARCHAR(150),
    open_time               TIME NOT NULL DEFAULT '08:00:00',
    close_time              TIME NOT NULL DEFAULT '21:30:00',
    latitude                DOUBLE PRECISION NOT NULL,
    longitude               DOUBLE PRECISION NOT NULL,
    image_url               VARCHAR(500),
    is_main_store           BOOLEAN NOT NULL DEFAULT FALSE,
    can_fulfill_online      BOOLEAN NOT NULL DEFAULT TRUE,
    can_click_and_collect   BOOLEAN NOT NULL DEFAULT TRUE,
    is_active               BOOLEAN NOT NULL DEFAULT TRUE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_stores_lat_lng CHECK (
        latitude BETWEEN -90.0 AND 90.0 AND
        longitude BETWEEN -180.0 AND 180.0
    )
);

CREATE INDEX idx_stores_spatial_active ON stores (latitude, longitude) WHERE is_active = TRUE;
CREATE INDEX idx_stores_province_district ON stores (province, district);

-- 1.2. Bảng Cấu hình Hạng Thẻ Thành viên VIP (CN 43: Chuẩn -> Bạc -> Vàng -> Kim Cương)
CREATE TABLE loyalty_tiers (
    id                      SMALLSERIAL PRIMARY KEY,
    tier_code               VARCHAR(30) NOT NULL UNIQUE,
    name                    VARCHAR(100) NOT NULL,
    min_annual_spend        NUMERIC(15, 2) NOT NULL DEFAULT 0,
    earn_rate_percent       NUMERIC(5, 2) NOT NULL DEFAULT 1.00,
    tier_discount_percent   NUMERIC(5, 2) NOT NULL DEFAULT 0.00,
    benefits_description    TEXT,
    display_order           SMALLINT NOT NULL DEFAULT 1,
    is_active               BOOLEAN NOT NULL DEFAULT TRUE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_loyalty_tier_code CHECK (tier_code IN ('STANDARD', 'SILVER', 'GOLD', 'DIAMOND')),
    CONSTRAINT chk_loyalty_rates CHECK (min_annual_spend >= 0 AND earn_rate_percent >= 0 AND tier_discount_percent >= 0)
);

-- 1.3. Bảng Cache Tọa độ Geocoding (CN 44: Tiết kiệm chi phí Google Maps API)
CREATE TABLE geocoding_cache (
    id                      BIGSERIAL PRIMARY KEY,
    query_hash              VARCHAR(64) NOT NULL UNIQUE,
    raw_query               TEXT NOT NULL,
    formatted_address       TEXT NOT NULL,
    province                VARCHAR(100),
    district                VARCHAR(100),
    ward                    VARCHAR(100),
    latitude                DOUBLE PRECISION NOT NULL,
    longitude               DOUBLE PRECISION NOT NULL,
    provider                VARCHAR(30) NOT NULL DEFAULT 'GOOGLE_MAPS',
    hit_count               INT NOT NULL DEFAULT 1,
    expires_at              TIMESTAMPTZ NOT NULL,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_geocoding_cache_coords ON geocoding_cache (latitude, longitude);
CREATE INDEX idx_geocoding_cache_expires ON geocoding_cache (expires_at);

-- ============================================================================
-- PHÂN HỆ 2: NGƯỜI DÙNG, XÁC THỰC OTP/OAUTH2, RBAC STORE SCOPE & SỔ ĐỊA CHỈ
-- (CN 01, CN 02, CN 03, CN 18, CN 35, CN 43, CN 44)
-- ============================================================================

-- 2.1. Bảng Người dùng - Cố định 3 Role kỹ thuật: CUSTOMER, STAFF, ADMIN (CN 03, CN 18, Mục 4.2)
CREATE TABLE users (
    id                      BIGSERIAL PRIMARY KEY,
    phone_number            VARCHAR(20) UNIQUE,
    is_phone_verified       BOOLEAN NOT NULL DEFAULT FALSE,
    email                   VARCHAR(150) UNIQUE,
    is_email_verified       BOOLEAN NOT NULL DEFAULT FALSE,
    google_sub              VARCHAR(100) UNIQUE,
    full_name               VARCHAR(150) NOT NULL,
    date_of_birth           DATE,
    avatar_url              VARCHAR(500),
    role                    VARCHAR(30) NOT NULL DEFAULT 'CUSTOMER',
    employee_code           VARCHAR(30) UNIQUE,
    job_title               VARCHAR(100),
    -- Khóa cứng vùng dữ liệu theo chi nhánh đối với STAFF (CN 03, CN 18)
    store_id                BIGINT REFERENCES stores(id) ON DELETE RESTRICT,
    status                  VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    token_version           INT NOT NULL DEFAULT 1,
    -- Thông tin Loyalty & Customer 360 (CN 35, CN 43)
    loyalty_tier_id         SMALLINT REFERENCES loyalty_tiers(id) ON DELETE SET NULL,
    loyalty_points          INT NOT NULL DEFAULT 0,
    annual_spend            NUMERIC(15, 2) NOT NULL DEFAULT 0,
    lifetime_spend          NUMERIC(15, 2) NOT NULL DEFAULT 0,
    completed_orders_count  INT NOT NULL DEFAULT 0,
    cancelled_orders_count  INT NOT NULL DEFAULT 0,
    customer_tags           VARCHAR(255),
    internal_care_notes     TEXT,
    last_login_at           TIMESTAMPTZ,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_users_role CHECK (
        role IN ('CUSTOMER', 'STAFF', 'ADMIN')
    ),
    CONSTRAINT chk_users_status CHECK (
        status IN ('ACTIVE', 'LOCKED', 'INACTIVE')
    ),
    CONSTRAINT chk_users_identity_required CHECK (
        phone_number IS NOT NULL OR google_sub IS NOT NULL OR email IS NOT NULL
    ),
    CONSTRAINT chk_users_staff_store_scope CHECK (
        (role = 'STAFF' AND store_id IS NOT NULL)
        OR (role IN ('CUSTOMER', 'ADMIN'))
    ),
    CONSTRAINT chk_users_loyalty_non_negative CHECK (
        loyalty_points >= 0 AND annual_spend >= 0 AND lifetime_spend >= 0
    )
);

CREATE INDEX idx_users_role_store ON users (role, store_id);
CREATE INDEX idx_users_phone ON users (phone_number);
CREATE INDEX idx_users_email ON users (email);
CREATE INDEX idx_users_full_name_trgm ON users USING GIN (full_name gin_trgm_ops);

-- 2.2. Bảng Yêu cầu OTP & Chống Spam Rate-Limit (CN 01, CN 04, CN 43, CN 44)
-- Hỗ trợ 2 loại tài khoản độc lập:
--   - Tài khoản SĐT: gửi OTP 6 số qua SMS (phone_number NOT NULL, email NULL)
--   - Tài khoản Google: gửi OTP 6 số qua Email (email NOT NULL, phone_number NULL)
CREATE TABLE otp_requests (
    id                      BIGSERIAL PRIMARY KEY,
    phone_number            VARCHAR(20),                           -- NULL nếu là tài khoản Google
    email                   VARCHAR(150),                          -- NULL nếu là tài khoản SĐT
    purpose                 VARCHAR(30) NOT NULL DEFAULT 'LOGIN',
    otp_hash                VARCHAR(255) NOT NULL,
    provider                VARCHAR(30) NOT NULL DEFAULT 'MOCK_OTP', -- MOCK_OTP | SPEED_SMS | MOCK_EMAIL_OTP | SMTP_EMAIL
    ip_address              VARCHAR(45),
    device_fingerprint      VARCHAR(150),
    turnstile_verified      BOOLEAN NOT NULL DEFAULT TRUE,
    attempt_count           SMALLINT NOT NULL DEFAULT 0,
    max_attempts            SMALLINT NOT NULL DEFAULT 5,
    is_used                 BOOLEAN NOT NULL DEFAULT FALSE,
    expires_at              TIMESTAMPTZ NOT NULL,
    verified_at             TIMESTAMPTZ,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_otp_purpose CHECK (
        purpose IN ('LOGIN', 'REDEEM_LOYALTY_POINTS', 'SENSITIVE_ACTION')
    ),
    CONSTRAINT chk_otp_identity_required CHECK (
        phone_number IS NOT NULL OR email IS NOT NULL
    )
);

CREATE INDEX idx_otp_phone_created ON otp_requests (phone_number, created_at DESC) WHERE phone_number IS NOT NULL;
CREATE INDEX idx_otp_email_created ON otp_requests (email, created_at DESC) WHERE email IS NOT NULL;
CREATE INDEX idx_otp_ip_created ON otp_requests (ip_address, created_at DESC);

-- 2.3. Bảng Sổ Địa chỉ Giao hàng Đa kênh của Khách hàng (CN 02, CN 11)
CREATE TABLE user_addresses (
    id                      BIGSERIAL PRIMARY KEY,
    user_id                 BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    label                   VARCHAR(50) DEFAULT 'Nhà riêng',
    recipient_name          VARCHAR(150) NOT NULL,
    recipient_phone         VARCHAR(20) NOT NULL,
    province                VARCHAR(100) NOT NULL,
    district                VARCHAR(100) NOT NULL,
    ward                    VARCHAR(100) NOT NULL,
    street_address          VARCHAR(255) NOT NULL,
    latitude                DOUBLE PRECISION,
    longitude               DOUBLE PRECISION,
    is_default              BOOLEAN NOT NULL DEFAULT FALSE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_user_addresses_user ON user_addresses (user_id, is_default DESC);
CREATE UNIQUE INDEX uq_user_addresses_one_default ON user_addresses (user_id) WHERE is_default = TRUE;

-- 2.4. Bảng Lịch sử Điều chuyển Nhân sự Chi nhánh (CN 18)
CREATE TABLE staff_branch_assignments (
    id                      BIGSERIAL PRIMARY KEY,
    staff_user_id           BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    from_store_id           BIGINT REFERENCES stores(id) ON DELETE SET NULL,
    to_store_id             BIGINT NOT NULL REFERENCES stores(id) ON DELETE RESTRICT,
    assigned_by_admin_id    BIGINT NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    reason                  VARCHAR(255),
    assigned_at             TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 2.5. Bảng Cấu hình Tham số Vận hành Hệ thống (Mục 4.3 Đặc tả v3)
CREATE TABLE system_configs (
    config_key              VARCHAR(80) PRIMARY KEY,
    config_value            VARCHAR(255) NOT NULL,
    data_type               VARCHAR(20) NOT NULL DEFAULT 'INTEGER',
    description             TEXT,
    updated_by_admin_id     BIGINT REFERENCES users(id) ON DELETE SET NULL,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_system_configs_type CHECK (
        data_type IN ('INTEGER', 'DECIMAL', 'BOOLEAN', 'STRING', 'JSON')
    )
);

-- ============================================================================
-- PHÂN HỆ 3: DANH MỤC ĐA CẤP, THƯƠNG HIỆU, SẢN PHẨM, SKU, JSONB & TƯƠNG THÍCH
-- (CN 05, CN 06, CN 07, CN 08, CN 09, CN 21, CN 22, CN 23)
-- ============================================================================

-- 3.1. Bảng Cây Danh mục Sản phẩm Đa cấp (CN 05, CN 08, CN 21)
CREATE TABLE categories (
    id                      BIGSERIAL PRIMARY KEY,
    parent_id               BIGINT REFERENCES categories(id) ON DELETE RESTRICT,
    name                    VARCHAR(150) NOT NULL,
    slug                    VARCHAR(180) NOT NULL UNIQUE,
    description             TEXT,
    icon_url                VARCHAR(500),
    spec_filter_template    JSONB NOT NULL DEFAULT '[]'::jsonb,
    display_order           INT NOT NULL DEFAULT 0,
    is_active               BOOLEAN NOT NULL DEFAULT TRUE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_categories_parent_order ON categories (parent_id, display_order);

-- 3.2. Bảng Thương hiệu (CN 05, CN 08)
CREATE TABLE brands (
    id                      BIGSERIAL PRIMARY KEY,
    name                    VARCHAR(120) NOT NULL UNIQUE,
    slug                    VARCHAR(150) NOT NULL UNIQUE,
    logo_url                VARCHAR(500),
    description             TEXT,
    display_order           INT NOT NULL DEFAULT 0,
    is_active               BOOLEAN NOT NULL DEFAULT TRUE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 3.3. Bảng Sản phẩm Gốc (SPU - Product) (CN 05, CN 06, CN 07, CN 09, CN 21, CN 42)
CREATE TABLE products (
    id                      BIGSERIAL PRIMARY KEY,
    category_id             BIGINT NOT NULL REFERENCES categories(id) ON DELETE RESTRICT,
    brand_id                BIGINT NOT NULL REFERENCES brands(id) ON DELETE RESTRICT,
    name                    VARCHAR(255) NOT NULL,
    slug                    VARCHAR(280) NOT NULL UNIQUE,
    product_type            VARCHAR(30) NOT NULL DEFAULT 'PHONE',
    requires_serial         BOOLEAN NOT NULL DEFAULT FALSE,
    warranty_months         SMALLINT NOT NULL DEFAULT 12,
    vat_rate                NUMERIC(5, 2) NOT NULL DEFAULT 10.00,
    short_description       TEXT,
    highlights              JSONB NOT NULL DEFAULT '[]'::jsonb,
    description             TEXT,
    thumbnail_url           VARCHAR(500),
    source_url              VARCHAR(600),
    specifications          JSONB NOT NULL DEFAULT '{}'::jsonb,
    min_price               NUMERIC(15, 2) NOT NULL DEFAULT 0,
    max_price               NUMERIC(15, 2) NOT NULL DEFAULT 0,
    rating_avg              NUMERIC(3, 2) NOT NULL DEFAULT 0.00,
    rating_count            INT NOT NULL DEFAULT 0,
    is_active               BOOLEAN NOT NULL DEFAULT TRUE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_products_type CHECK (product_type IN ('PHONE', 'ACCESSORY', 'COMPONENT')),
    CONSTRAINT chk_products_vat CHECK (vat_rate IN (0.00, 5.00, 8.00, 10.00)),
    CONSTRAINT chk_products_rating CHECK (rating_avg BETWEEN 0.00 AND 5.00 AND rating_count >= 0)
);

CREATE INDEX idx_products_category_brand ON products (category_id, brand_id, is_active);
CREATE INDEX idx_products_price_active ON products (min_price, is_active);
CREATE INDEX idx_products_name_trgm ON products USING GIN (name gin_trgm_ops);
CREATE INDEX idx_products_specs_gin ON products USING GIN (specifications jsonb_path_ops);

-- 3.4. Bảng Biến thể Sản phẩm (SKU) (CN 06, CN 07, CN 09, CN 19, CN 21)
CREATE TABLE product_skus (
    id                      BIGSERIAL PRIMARY KEY,
    product_id              BIGINT NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    sku_code                VARCHAR(80) NOT NULL UNIQUE,
    barcode                 VARCHAR(80) UNIQUE,
    name                    VARCHAR(255) NOT NULL,
    variant_attributes      JSONB NOT NULL DEFAULT '{}'::jsonb,
    tech_specs              JSONB NOT NULL DEFAULT '{}'::jsonb,
    list_price              NUMERIC(15, 2) NOT NULL,
    sale_price              NUMERIC(15, 2) NOT NULL,
    weight_grams            INT NOT NULL DEFAULT 250,
    thumbnail_url           VARCHAR(500),
    is_active               BOOLEAN NOT NULL DEFAULT TRUE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_sku_prices CHECK (list_price >= 0 AND sale_price >= 0 AND sale_price <= list_price),
    CONSTRAINT chk_sku_weight CHECK (weight_grams > 0)
);

CREATE INDEX idx_skus_product_active ON product_skus (product_id, is_active);
CREATE INDEX idx_skus_sale_price ON product_skus (sale_price);
CREATE INDEX idx_skus_variant_attrs_gin ON product_skus USING GIN (variant_attributes jsonb_path_ops);
CREATE INDEX idx_skus_tech_specs_gin ON product_skus USING GIN (tech_specs jsonb_path_ops);

-- 3.5. Bảng Thư viện Hình ảnh Sản phẩm & Biến thể (CN 07)
CREATE TABLE product_images (
    id                      BIGSERIAL PRIMARY KEY,
    product_id              BIGINT NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    sku_id                  BIGINT REFERENCES product_skus(id) ON DELETE SET NULL,
    image_url               VARCHAR(500) NOT NULL,
    alt_text                VARCHAR(255),
    color_label             VARCHAR(100),
    source_page_url         VARCHAR(600),
    display_order           SMALLINT NOT NULL DEFAULT 0,
    is_primary              BOOLEAN NOT NULL DEFAULT FALSE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_product_images_product_sku ON product_images (product_id, sku_id, display_order);
CREATE INDEX idx_product_images_product_color ON product_images (product_id, color_label, display_order);

-- 3.6. Bảng Danh mục Dòng máy & Tương thích Phụ kiện (Device Compatibility - CN 22)
CREATE TABLE device_models (
    id                      BIGSERIAL PRIMARY KEY,
    brand_id                BIGINT NOT NULL REFERENCES brands(id) ON DELETE RESTRICT,
    product_id              BIGINT REFERENCES products(id) ON DELETE SET NULL,
    model_name              VARCHAR(150) NOT NULL,
    slug                    VARCHAR(180) NOT NULL UNIQUE,
    release_year            SMALLINT,
    is_active               BOOLEAN NOT NULL DEFAULT TRUE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE accessory_device_compatibilities (
    id                      BIGSERIAL PRIMARY KEY,
    accessory_product_id    BIGINT NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    device_model_id         BIGINT NOT NULL REFERENCES device_models(id) ON DELETE CASCADE,
    compatibility_note      VARCHAR(255),
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_accessory_device UNIQUE (accessory_product_id, device_model_id)
);

CREATE INDEX idx_compat_device_model ON accessory_device_compatibilities (device_model_id, accessory_product_id);

-- 3.7. Bảng Cấu hình Gợi ý Mua kèm Trợ giá (Cross-selling Combo - CN 23)
CREATE TABLE cross_sell_combos (
    id                      BIGSERIAL PRIMARY KEY,
    main_product_id         BIGINT NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    companion_sku_id        BIGINT NOT NULL REFERENCES product_skus(id) ON DELETE CASCADE,
    discount_type           VARCHAR(20) NOT NULL DEFAULT 'PERCENTAGE',
    discount_value          NUMERIC(15, 2) NOT NULL,
    max_quantity_per_order  SMALLINT NOT NULL DEFAULT 1,
    display_order           SMALLINT NOT NULL DEFAULT 0,
    is_active               BOOLEAN NOT NULL DEFAULT TRUE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_cross_sell_discount_type CHECK (discount_type IN ('PERCENTAGE', 'FIXED_AMOUNT', 'COMBO_PRICE')),
    CONSTRAINT chk_cross_sell_value CHECK (discount_value >= 0),
    CONSTRAINT uq_cross_sell_main_companion UNIQUE (main_product_id, companion_sku_id)
);

-- ============================================================================
-- PHÂN HỆ 4: KHO HÀNG 2 LỚP, NHÀ CUNG CẤP, NHẬP KHO, MÃ IMEI & ĐIỀU CHUYỂN KHO
-- (CN 12, CN 20, CN 30, CN 37, CN 38)
-- ============================================================================

-- 4.1. Bảng Tồn kho 2 Lớp theo Cửa hàng & Biến thể SKU (CN 20, CN 30, CN 38, Mục 4.3)
-- Lưu ý: transfer_hold_quantity là phần con nằm trong reserved_quantity (reserved_quantity >= transfer_hold_quantity >= 0)
CREATE TABLE store_inventories (
    id                      BIGSERIAL PRIMARY KEY,
    store_id                BIGINT NOT NULL REFERENCES stores(id) ON DELETE RESTRICT,
    sku_id                  BIGINT NOT NULL REFERENCES product_skus(id) ON DELETE RESTRICT,
    quantity                INT NOT NULL DEFAULT 0,
    reserved_quantity       INT NOT NULL DEFAULT 0,
    transfer_hold_quantity  INT NOT NULL DEFAULT 0,
    available_quantity      INT GENERATED ALWAYS AS (quantity - reserved_quantity) STORED,
    low_stock_threshold     INT NOT NULL DEFAULT 5,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_store_sku_inventory UNIQUE (store_id, sku_id),
    CONSTRAINT chk_store_inventory_non_negative CHECK (
        quantity >= reserved_quantity AND
        reserved_quantity >= transfer_hold_quantity AND
        transfer_hold_quantity >= 0
    )
);

CREATE INDEX idx_store_inventories_sku_avail ON store_inventories (sku_id, available_quantity) WHERE available_quantity > 0;
CREATE INDEX idx_store_inventories_store_avail ON store_inventories (store_id, available_quantity);

-- 4.2. Bảng Nhà Cung Cấp / Nhà Phân Phối (CN 37)
CREATE TABLE suppliers (
    id                      BIGSERIAL PRIMARY KEY,
    code                    VARCHAR(50) NOT NULL UNIQUE,
    name                    VARCHAR(200) NOT NULL,
    tax_code                VARCHAR(30),
    contact_person          VARCHAR(150),
    phone                   VARCHAR(20),
    email                   VARCHAR(150),
    address                 VARCHAR(300),
    is_active               BOOLEAN NOT NULL DEFAULT TRUE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 4.3. Bảng Phiếu Nhập Kho (Goods Receipt - CN 37)
CREATE TABLE goods_receipts (
    id                      BIGSERIAL PRIMARY KEY,
    receipt_code            VARCHAR(50) NOT NULL UNIQUE,
    supplier_id             BIGINT NOT NULL REFERENCES suppliers(id) ON DELETE RESTRICT,
    store_id                BIGINT NOT NULL REFERENCES stores(id) ON DELETE RESTRICT,
    created_by_user_id      BIGINT NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    approved_by_user_id     BIGINT REFERENCES users(id) ON DELETE RESTRICT,
    status                  VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    total_quantity          INT NOT NULL DEFAULT 0,
    total_cost_amount       NUMERIC(15, 2) NOT NULL DEFAULT 0,
    note                    TEXT,
    completed_at            TIMESTAMPTZ,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_goods_receipts_status CHECK (status IN ('DRAFT', 'COMPLETED', 'CANCELLED'))
);

CREATE TABLE goods_receipt_items (
    id                      BIGSERIAL PRIMARY KEY,
    goods_receipt_id        BIGINT NOT NULL REFERENCES goods_receipts(id) ON DELETE CASCADE,
    sku_id                  BIGINT NOT NULL REFERENCES product_skus(id) ON DELETE RESTRICT,
    quantity                INT NOT NULL CHECK (quantity > 0),
    unit_cost               NUMERIC(15, 2) NOT NULL CHECK (unit_cost >= 0),
    total_cost              NUMERIC(15, 2) GENERATED ALWAYS AS (quantity * unit_cost) STORED,
    CONSTRAINT uq_receipt_sku UNIQUE (goods_receipt_id, sku_id)
);

-- 4.4. Bảng Quản lý Vòng đời Mã IMEI / Serial & Bảo hành Điện tử (CN 12, CN 19, CN 29, CN 37, CN 38, CN 39, Mục 4.1)
CREATE TABLE product_serials (
    id                      BIGSERIAL PRIMARY KEY,
    serial_number           VARCHAR(30) NOT NULL UNIQUE,
    is_imei_luhn_valid      BOOLEAN NOT NULL DEFAULT TRUE,
    sku_id                  BIGINT NOT NULL REFERENCES product_skus(id) ON DELETE RESTRICT,
    current_store_id        BIGINT REFERENCES stores(id) ON DELETE RESTRICT,
    goods_receipt_id        BIGINT REFERENCES goods_receipts(id) ON DELETE RESTRICT,
    status                  VARCHAR(30) NOT NULL DEFAULT 'IN_STOCK',
    sold_store_id           BIGINT REFERENCES stores(id) ON DELETE RESTRICT,
    sold_to_user_id         BIGINT REFERENCES users(id) ON DELETE SET NULL,
    customer_phone          VARCHAR(20),
    customer_name           VARCHAR(150),
    sold_at                 TIMESTAMPTZ,
    warranty_months         SMALLINT NOT NULL DEFAULT 12,
    warranty_activated_at   TIMESTAMPTZ,
    warranty_expires_at     TIMESTAMPTZ,
    warranty_status         VARCHAR(30) NOT NULL DEFAULT 'NOT_ACTIVATED',
    replaced_by_serial_id   BIGINT REFERENCES product_serials(id) ON DELETE SET NULL,
    note                    TEXT,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_product_serials_status CHECK (
        status IN (
            'IN_STOCK',
            'RESERVED_ORDER',
            'SHIPPING_WITH_ORDER',
            'SOLD',
            'RETURNED_DEFECTIVE',
            'IN_TRANSIT',
            'WARRANTY_VENDOR',
            'RETURNED_TO_SUPPLIER'
        )
    ),
    CONSTRAINT chk_product_serials_warranty_status CHECK (
        warranty_status IN ('NOT_ACTIVATED', 'ACTIVE', 'EXPIRED', 'VOIDED_BY_RMA')
    )
);

CREATE INDEX idx_serials_sku_store_status ON product_serials (sku_id, current_store_id, status);
CREATE INDEX idx_serials_customer_phone ON product_serials (customer_phone) WHERE status IN ('SOLD', 'RETURNED_DEFECTIVE');
CREATE INDEX idx_serials_sold_user ON product_serials (sold_to_user_id) WHERE status IN ('SOLD', 'RETURNED_DEFECTIVE');

-- 4.5. Bảng Điều chuyển Kho Liên Chi nhánh (Stock Transfer - CN 38)
CREATE TABLE stock_transfers (
    id                      BIGSERIAL PRIMARY KEY,
    transfer_code           VARCHAR(50) NOT NULL UNIQUE,
    from_store_id           BIGINT NOT NULL REFERENCES stores(id) ON DELETE RESTRICT,
    to_store_id             BIGINT NOT NULL REFERENCES stores(id) ON DELETE RESTRICT,
    status                  VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    created_by_user_id      BIGINT NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    approved_by_user_id     BIGINT REFERENCES users(id) ON DELETE RESTRICT,
    shipped_by_user_id      BIGINT REFERENCES users(id) ON DELETE RESTRICT,
    received_by_user_id     BIGINT REFERENCES users(id) ON DELETE RESTRICT,
    note                    TEXT,
    approved_at             TIMESTAMPTZ,
    shipped_at              TIMESTAMPTZ,
    received_at             TIMESTAMPTZ,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_transfer_different_stores CHECK (from_store_id <> to_store_id),
    CONSTRAINT chk_transfer_status CHECK (
        status IN ('PENDING', 'APPROVED', 'TRANSFER_HOLD', 'IN_TRANSIT', 'COMPLETED', 'CANCELLED')
    )
);

CREATE TABLE stock_transfer_items (
    id                      BIGSERIAL PRIMARY KEY,
    stock_transfer_id       BIGINT NOT NULL REFERENCES stock_transfers(id) ON DELETE CASCADE,
    sku_id                  BIGINT NOT NULL REFERENCES product_skus(id) ON DELETE RESTRICT,
    requested_quantity      INT NOT NULL CHECK (requested_quantity > 0),
    shipped_quantity        INT NOT NULL DEFAULT 0 CHECK (shipped_quantity >= 0),
    received_quantity       INT NOT NULL DEFAULT 0 CHECK (received_quantity >= 0),
    CONSTRAINT uq_transfer_sku UNIQUE (stock_transfer_id, sku_id)
);

CREATE TABLE stock_transfer_serials (
    id                      BIGSERIAL PRIMARY KEY,
    stock_transfer_item_id  BIGINT NOT NULL REFERENCES stock_transfer_items(id) ON DELETE CASCADE,
    serial_id               BIGINT NOT NULL REFERENCES product_serials(id) ON DELETE RESTRICT,
    scanned_out_by          BIGINT REFERENCES users(id) ON DELETE SET NULL,
    scanned_out_at          TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    scanned_in_by           BIGINT REFERENCES users(id) ON DELETE SET NULL,
    scanned_in_at           TIMESTAMPTZ,
    is_received_verified    BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT uq_transfer_item_serial UNIQUE (stock_transfer_item_id, serial_id)
);

-- ============================================================================
-- PHÂN HỆ 5: GIỎ HÀNG BỀN VỮNG, VOUCHER & FLASH SALE REAL-TIME (CN 10, CN 40)
-- ============================================================================

-- 5.1. Bảng Giỏ hàng Bền vững theo Tài khoản (CN 10)
CREATE TABLE carts (
    id                      BIGSERIAL PRIMARY KEY,
    user_id                 BIGINT NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE cart_items (
    id                      BIGSERIAL PRIMARY KEY,
    cart_id                 BIGINT NOT NULL REFERENCES carts(id) ON DELETE CASCADE,
    sku_id                  BIGINT NOT NULL REFERENCES product_skus(id) ON DELETE CASCADE,
    quantity                INT NOT NULL DEFAULT 1 CHECK (quantity > 0),
    is_selected             BOOLEAN NOT NULL DEFAULT TRUE,
    cross_sell_combo_id     BIGINT REFERENCES cross_sell_combos(id) ON DELETE SET NULL,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_cart_sku_combo UNIQUE (cart_id, sku_id, cross_sell_combo_id)
);

-- 5.2. Bảng Chiến dịch Mã giảm giá Voucher (CN 40)
CREATE TABLE vouchers (
    id                      BIGSERIAL PRIMARY KEY,
    code                    VARCHAR(50) NOT NULL UNIQUE,
    name                    VARCHAR(200) NOT NULL,
    description             TEXT,
    discount_type           VARCHAR(20) NOT NULL,
    discount_value          NUMERIC(15, 2) NOT NULL CHECK (discount_value > 0),
    max_discount_amount     NUMERIC(15, 2),
    min_order_amount        NUMERIC(15, 2) NOT NULL DEFAULT 0,
    total_quota             INT NOT NULL CHECK (total_quota > 0),
    used_count              INT NOT NULL DEFAULT 0,
    usage_limit_per_user    SMALLINT NOT NULL DEFAULT 1,
    start_at                TIMESTAMPTZ NOT NULL,
    end_at                  TIMESTAMPTZ NOT NULL,
    is_active               BOOLEAN NOT NULL DEFAULT TRUE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_voucher_type CHECK (discount_type IN ('PERCENTAGE', 'FIXED_AMOUNT')),
    CONSTRAINT chk_voucher_quota CHECK (used_count >= 0 AND used_count <= total_quota),
    CONSTRAINT chk_voucher_time CHECK (end_at > start_at)
);

-- 5.3. Bảng Chiến dịch Giờ vàng Flash Sale Đếm ngược (CN 40)
CREATE TABLE flash_sale_campaigns (
    id                      BIGSERIAL PRIMARY KEY,
    name                    VARCHAR(200) NOT NULL,
    banner_url              VARCHAR(500),
    start_at                TIMESTAMPTZ NOT NULL,
    end_at                  TIMESTAMPTZ NOT NULL,
    status                  VARCHAR(20) NOT NULL DEFAULT 'SCHEDULED',
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_flash_sale_status CHECK (status IN ('SCHEDULED', 'ACTIVE', 'ENDED', 'CANCELLED')),
    CONSTRAINT chk_flash_sale_time CHECK (end_at > start_at)
);

CREATE TABLE flash_sale_items (
    id                      BIGSERIAL PRIMARY KEY,
    campaign_id             BIGINT NOT NULL REFERENCES flash_sale_campaigns(id) ON DELETE CASCADE,
    sku_id                  BIGINT NOT NULL REFERENCES product_skus(id) ON DELETE CASCADE,
    flash_sale_price        NUMERIC(15, 2) NOT NULL CHECK (flash_sale_price >= 0),
    quota_quantity          INT NOT NULL CHECK (quota_quantity > 0),
    sold_quantity           INT NOT NULL DEFAULT 0,
    max_per_customer        SMALLINT NOT NULL DEFAULT 1 CHECK (max_per_customer > 0),
    CONSTRAINT uq_flash_campaign_sku UNIQUE (campaign_id, sku_id),
    CONSTRAINT chk_flash_sale_quota CHECK (sold_quantity >= 0 AND sold_quantity <= quota_quantity)
);

-- ============================================================================
-- PHÂN HỆ 6: ĐƠN HÀNG ĐA KÊNH O2O, TÁCH ĐƠN CON, CLICK & COLLECT, POS,
-- THANH TOÁN, VẬN CHUYỂN 3PL & HÓA ĐƠN ĐIỆN TỬ VAT
-- (CN 11, 13, 14, 15, 16, 19, 24, 25, 26, 29, 30, 36, 41, 42, 43)
-- ============================================================================

-- 6.1. Bảng Đơn hàng Trung tâm (Hỗ trợ Parent Order & Sub-Order cho CN 24 Split Order)
CREATE TABLE orders (
    id                      BIGSERIAL PRIMARY KEY,
    order_code              VARCHAR(40) NOT NULL UNIQUE,
    parent_order_id         BIGINT REFERENCES orders(id) ON DELETE RESTRICT,
    is_split_parent         BOOLEAN NOT NULL DEFAULT FALSE,
    order_channel           VARCHAR(30) NOT NULL,
    store_id                BIGINT REFERENCES stores(id) ON DELETE RESTRICT,
    user_id                 BIGINT REFERENCES users(id) ON DELETE SET NULL,
    customer_name           VARCHAR(150) NOT NULL,
    customer_phone          VARCHAR(20) NOT NULL,
    customer_email          VARCHAR(150),
    processed_by_staff_id   BIGINT REFERENCES users(id) ON DELETE SET NULL,
    shipping_province       VARCHAR(100),
    shipping_district       VARCHAR(100),
    shipping_ward           VARCHAR(100),
    shipping_street_address VARCHAR(255),
    shipping_latitude       DOUBLE PRECISION,
    shipping_longitude      DOUBLE PRECISION,
    distance_km             NUMERIC(8, 2),
    expected_pickup_at      TIMESTAMPTZ,
    pickup_hold_expires_at  TIMESTAMPTZ,
    payment_method               VARCHAR(30) NOT NULL,
    actual_payment_method        VARCHAR(30),
    payment_confirmed_by_user_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    payment_status               VARCHAR(30) NOT NULL DEFAULT 'UNPAID',
    payment_expires_at      TIMESTAMPTZ,
    paid_at                 TIMESTAMPTZ,
    order_status            VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    subtotal_amount         NUMERIC(15, 2) NOT NULL DEFAULT 0,
    shipping_fee            NUMERIC(15, 2) NOT NULL DEFAULT 0,
    voucher_id              BIGINT REFERENCES vouchers(id) ON DELETE SET NULL,
    voucher_discount_amount NUMERIC(15, 2) NOT NULL DEFAULT 0,
    combo_discount_amount   NUMERIC(15, 2) NOT NULL DEFAULT 0,
    loyalty_points_redeemed INT NOT NULL DEFAULT 0,
    loyalty_discount_amount NUMERIC(15, 2) NOT NULL DEFAULT 0,
    total_vat_amount        NUMERIC(15, 2) NOT NULL DEFAULT 0,
    total_amount            NUMERIC(15, 2) NOT NULL DEFAULT 0,
    refunded_amount         NUMERIC(15, 2) NOT NULL DEFAULT 0,
    loyalty_points_earned   INT NOT NULL DEFAULT 0,
    requires_vat_invoice    BOOLEAN NOT NULL DEFAULT FALSE,
    note                    TEXT,
    cancel_reason           VARCHAR(255),
    cancelled_by_user_id    BIGINT REFERENCES users(id) ON DELETE SET NULL,
    cancelled_at            TIMESTAMPTZ,
    completed_at            TIMESTAMPTZ,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_orders_channel CHECK (
        order_channel IN ('DELIVERY', 'CLICK_AND_COLLECT', 'IN_STORE_POS')
    ),
    CONSTRAINT chk_orders_payment_method CHECK (
        payment_method IN ('COD', 'VIETQR', 'CASH')
    ),
    CONSTRAINT chk_orders_actual_payment_method CHECK (
        actual_payment_method IS NULL OR actual_payment_method IN ('CASH', 'BANK_TRANSFER')
    ),
    CONSTRAINT chk_orders_payment_status CHECK (
        payment_status IN (
            'UNPAID',
            'PENDING',
            'PAID',
            'FAILED',
            'REFUND_PENDING',
            'PARTIALLY_REFUNDED',
            'REFUNDED'
        )
    ),
    CONSTRAINT chk_orders_status CHECK (
        order_status IN (
            'PENDING',
            'CONFIRMED',
            'PREPARING',
            'READY_FOR_PICKUP',
            'SHIPPING',
            'DELIVERY_FAILED',
            'COMPLETED',
            'CANCELLED',
            'RETURNED_RMA'
        )
    ),
    CONSTRAINT chk_orders_amounts_non_negative CHECK (
        subtotal_amount >= 0 AND shipping_fee >= 0 AND total_amount >= 0 AND
        refunded_amount >= 0 AND refunded_amount <= total_amount
    )
);

CREATE INDEX idx_orders_user_status ON orders (user_id, order_status, created_at DESC);
CREATE INDEX idx_orders_store_status ON orders (store_id, order_status, created_at DESC);
CREATE INDEX idx_orders_parent ON orders (parent_order_id) WHERE parent_order_id IS NOT NULL;
CREATE INDEX idx_orders_cron_payment_timeout ON orders (payment_expires_at)
    WHERE order_status = 'PENDING' AND payment_status IN ('UNPAID', 'PENDING');
CREATE INDEX idx_orders_cron_pickup_timeout ON orders (pickup_hold_expires_at)
    WHERE order_channel = 'CLICK_AND_COLLECT' AND order_status IN ('PENDING', 'CONFIRMED', 'READY_FOR_PICKUP');
CREATE INDEX idx_orders_kpi_reporting ON orders (store_id, order_channel, completed_at)
    WHERE order_status = 'COMPLETED' AND payment_status IN ('PAID', 'PARTIALLY_REFUNDED');

-- 6.2. Bảng Chi tiết Sản phẩm trong Đơn hàng (Order Items)
CREATE TABLE order_items (
    id                          BIGSERIAL PRIMARY KEY,
    order_id                    BIGINT NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    sku_id                      BIGINT NOT NULL REFERENCES product_skus(id) ON DELETE RESTRICT,
    product_name_snapshot       VARCHAR(255) NOT NULL,
    sku_name_snapshot           VARCHAR(255) NOT NULL,
    sku_code_snapshot           VARCHAR(80),
    variant_attributes_snapshot JSONB NOT NULL DEFAULT '{}'::jsonb,
    thumbnail_url_snapshot      VARCHAR(500),
    requires_serial             BOOLEAN NOT NULL DEFAULT FALSE,
    quantity                INT NOT NULL CHECK (quantity > 0),
    list_price              NUMERIC(15, 2) NOT NULL,
    unit_price              NUMERIC(15, 2) NOT NULL,
    discount_amount         NUMERIC(15, 2) NOT NULL DEFAULT 0,
    vat_rate                NUMERIC(5, 2) NOT NULL DEFAULT 10.00,
    vat_amount              NUMERIC(15, 2) NOT NULL DEFAULT 0,
    line_total_amount       NUMERIC(15, 2) NOT NULL,
    flash_sale_item_id      BIGINT REFERENCES flash_sale_items(id) ON DELETE SET NULL,
    cross_sell_combo_id     BIGINT REFERENCES cross_sell_combos(id) ON DELETE SET NULL,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_order_items_order ON order_items (order_id);
CREATE INDEX idx_order_items_sku ON order_items (sku_id);

-- 6.3. Bảng Gán Mã IMEI / Serial Thực tế vào Từng Dòng Đơn hàng - Hỗ trợ 1-N IMEI & Đổi trả 1 phần (CN 14, 16, 19, 29, 39)
CREATE TABLE order_item_serials (
    id                      BIGSERIAL PRIMARY KEY,
    order_id                BIGINT NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    order_item_id           BIGINT NOT NULL REFERENCES order_items(id) ON DELETE CASCADE,
    serial_id               BIGINT NOT NULL REFERENCES product_serials(id) ON DELETE RESTRICT,
    serial_status           VARCHAR(30) NOT NULL DEFAULT 'RESERVED_ORDER',
    replaced_by_serial_id   BIGINT REFERENCES product_serials(id) ON DELETE SET NULL,
    scanned_by_staff_id     BIGINT REFERENCES users(id) ON DELETE SET NULL,
    scanned_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_order_item_serial UNIQUE (order_item_id, serial_id),
    CONSTRAINT chk_order_item_serial_status CHECK (
        serial_status IN ('RESERVED_ORDER', 'SHIPPING_WITH_ORDER', 'SOLD', 'RETURNED_DEFECTIVE')
    )
);

CREATE INDEX idx_order_item_serials_order ON order_item_serials (order_id);
CREATE INDEX idx_order_item_serials_serial ON order_item_serials (serial_id);

-- 6.4. Bảng Nhật ký Thay đổi Trạng thái Đơn hàng (Audit Trail - CN 16)
CREATE TABLE order_status_histories (
    id                      BIGSERIAL PRIMARY KEY,
    order_id                BIGINT NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    from_status             VARCHAR(30),
    to_status               VARCHAR(30) NOT NULL,
    changed_by_user_id      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    change_source           VARCHAR(30) NOT NULL DEFAULT 'USER',
    note                    TEXT,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_order_histories_order ON order_status_histories (order_id, created_at DESC);

-- 6.5. Bảng Lịch sử Sử dụng & Hoàn lượt Voucher (CN 40)
CREATE TABLE voucher_usages (
    id                      BIGSERIAL PRIMARY KEY,
    voucher_id              BIGINT NOT NULL REFERENCES vouchers(id) ON DELETE RESTRICT,
    user_id                 BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    order_id                BIGINT NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    discount_amount         NUMERIC(15, 2) NOT NULL,
    status                  VARCHAR(20) NOT NULL DEFAULT 'APPLIED',
    used_at                 TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    restored_at             TIMESTAMPTZ,
    CONSTRAINT chk_voucher_usage_status CHECK (status IN ('APPLIED', 'RESTORED'))
);

CREATE INDEX idx_voucher_usages_voucher_user ON voucher_usages (voucher_id, user_id, status);

-- 6.6. Bảng Lịch sử Giao dịch Điểm Thưởng Thành viên Loyalty (CN 43)
CREATE TABLE loyalty_point_transactions (
    id                      BIGSERIAL PRIMARY KEY,
    user_id                 BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    order_id                BIGINT REFERENCES orders(id) ON DELETE SET NULL,
    transaction_type        VARCHAR(30) NOT NULL,
    points_delta            INT NOT NULL,
    balance_after           INT NOT NULL CHECK (balance_after >= 0),
    otp_verified            BOOLEAN NOT NULL DEFAULT FALSE,
    description             VARCHAR(255),
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_loyalty_tx_type CHECK (
        transaction_type IN ('EARN', 'REDEEM', 'REFUND_REDEEM', 'REVOKE_EARN', 'ADMIN_ADJUST')
    )
);

CREATE INDEX idx_loyalty_tx_user ON loyalty_point_transactions (user_id, created_at DESC);

-- 6.7. Bảng Giao dịch Thanh toán & Chống trùng lặp Webhook/IPN Idempotency (SePay VietQR, COD, CASH - CN 13)
CREATE TABLE payment_transactions (
    id                      BIGSERIAL PRIMARY KEY,
    order_id                BIGINT NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    transaction_code        VARCHAR(60) NOT NULL UNIQUE,
    payment_provider        VARCHAR(30) NOT NULL,
    amount                  NUMERIC(15, 2) NOT NULL CHECK (amount >= 0),
    status                  VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    vietqr_string           TEXT,
    bank_account_no         VARCHAR(50),
    transfer_content        VARCHAR(100),
    gateway_transaction_id  VARCHAR(100) UNIQUE,
    ipn_signature_verified  BOOLEAN NOT NULL DEFAULT FALSE,
    raw_callback_payload    JSONB,
    expires_at              TIMESTAMPTZ,
    paid_at                 TIMESTAMPTZ,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_payment_tx_provider CHECK (
        payment_provider IN ('COD', 'VIETQR', 'SEPAY', 'CASH')
    ),
    CONSTRAINT chk_payment_tx_status CHECK (
        status IN ('PENDING', 'SUCCESS', 'FAILED', 'EXPIRED', 'REFUNDED')
    )
);

CREATE INDEX idx_payment_tx_order ON payment_transactions (order_id);

-- 6.8. Bảng Vận đơn Hãng Vận chuyển 3PL (GHN, GHTK - CN 41)
CREATE TABLE shipments (
    id                      BIGSERIAL PRIMARY KEY,
    order_id                BIGINT NOT NULL UNIQUE REFERENCES orders(id) ON DELETE CASCADE,
    store_id                BIGINT NOT NULL REFERENCES stores(id) ON DELETE RESTRICT,
    carrier_code            VARCHAR(30) NOT NULL,
    tracking_code           VARCHAR(80) UNIQUE,
    shipping_label_url      VARCHAR(500),
    total_weight_grams      INT NOT NULL DEFAULT 250,
    cod_collect_amount      NUMERIC(15, 2) NOT NULL DEFAULT 0,
    carrier_shipping_fee    NUMERIC(15, 2) NOT NULL DEFAULT 0,
    shipment_status         VARCHAR(30) NOT NULL DEFAULT 'READY_TO_PICK',
    pushed_by_staff_id      BIGINT REFERENCES users(id) ON DELETE SET NULL,
    pushed_at               TIMESTAMPTZ,
    picked_up_at            TIMESTAMPTZ,
    delivered_at            TIMESTAMPTZ,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_shipment_carrier CHECK (carrier_code IN ('GHN', 'GHTK', 'SELF_DELIVERY')),
    CONSTRAINT chk_shipment_status CHECK (
        shipment_status IN (
            'READY_TO_PICK',
            'PICKING',
            'STORING',
            'DELIVERING',
            'DELIVERED',
            'DELIVERY_FAILED',
            'RETURNING',
            'RETURNED',
            'CANCELLED'
        )
    )
);

CREATE TABLE shipment_tracking_logs (
    id                      BIGSERIAL PRIMARY KEY,
    shipment_id             BIGINT NOT NULL REFERENCES shipments(id) ON DELETE CASCADE,
    webhook_event_id        VARCHAR(100) UNIQUE,
    carrier_status          VARCHAR(50) NOT NULL,
    mapped_status           VARCHAR(30) NOT NULL,
    location_description    VARCHAR(255),
    webhook_payload         JSONB,
    event_time              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_shipment_logs_shipment ON shipment_tracking_logs (shipment_id, event_time DESC);

-- 6.9. Bảng Hóa đơn Điện tử VAT Tự động (VNPT / Viettel / MISA - CN 42)
CREATE TABLE vat_invoices (
    id                      BIGSERIAL PRIMARY KEY,
    order_id                BIGINT NOT NULL UNIQUE REFERENCES orders(id) ON DELETE RESTRICT,
    buyer_tax_code          VARCHAR(30) NOT NULL,
    buyer_company_name      VARCHAR(255) NOT NULL,
    buyer_address           VARCHAR(300) NOT NULL,
    receiver_email          VARCHAR(150) NOT NULL,
    provider                VARCHAR(30) NOT NULL DEFAULT 'MISA_MEINVOICE',
    invoice_template_code   VARCHAR(30),
    invoice_series          VARCHAR(30),
    invoice_number          VARCHAR(30),
    tax_authority_code      VARCHAR(100),
    amount_before_vat       NUMERIC(15, 2) NOT NULL,
    total_vat_amount        NUMERIC(15, 2) NOT NULL,
    total_amount_with_vat   NUMERIC(15, 2) NOT NULL,
    vat_breakdown           JSONB NOT NULL DEFAULT '[]'::jsonb,
    pdf_download_url        VARCHAR(500),
    xml_download_url        VARCHAR(500),
    status                  VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    issued_at               TIMESTAMPTZ,
    email_sent_at           TIMESTAMPTZ,
    error_message           TEXT,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_vat_invoice_status CHECK (status IN ('PENDING', 'ISSUED', 'FAILED', 'CANCELLED'))
);

-- ============================================================================
-- PHÂN HỆ 7: SỔ CÁI BIẾN ĐỘNG TỒN KHO & ĐỔI TRẢ BẢO HÀNH RMA (CN 20, CN 39)
-- ============================================================================

-- 7.1. Bảng Sổ cái Nhật ký Biến động Tồn kho (Inventory Audit Ledger)
CREATE TABLE inventory_transactions (
    id                      BIGSERIAL PRIMARY KEY,
    store_id                BIGINT NOT NULL REFERENCES stores(id) ON DELETE RESTRICT,
    sku_id                  BIGINT NOT NULL REFERENCES product_skus(id) ON DELETE RESTRICT,
    transaction_type        VARCHAR(40) NOT NULL,
    quantity_change         INT NOT NULL DEFAULT 0,
    reserved_change         INT NOT NULL DEFAULT 0,
    transfer_hold_change    INT NOT NULL DEFAULT 0,
    quantity_after          INT NOT NULL,
    reserved_after          INT NOT NULL,
    reference_type          VARCHAR(40) NOT NULL,
    reference_id            BIGINT NOT NULL,
    performed_by_user_id    BIGINT REFERENCES users(id) ON DELETE SET NULL,
    note                    VARCHAR(255),
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_inv_tx_type CHECK (
        transaction_type IN (
            'GOODS_RECEIPT_IN',
            'STOCKTAKE_ADJUST',
            'ORDER_RESERVE',
            'ORDER_RELEASE_RESERVE',
            'ORDER_FULFILL_DEDUCT',
            'POS_DIRECT_DEDUCT',
            'TRANSFER_HOLD_LOCK',
            'TRANSFER_SHIP_OUT',
            'TRANSFER_RECEIVE_IN',
            'RMA_DEFECTIVE_RETURN',
            'RMA_REPLACEMENT_ISSUE'
        )
    )
);

CREATE INDEX idx_inv_tx_store_sku ON inventory_transactions (store_id, sku_id, created_at DESC);

-- 7.2. Bảng Quy trình Đổi/Trả Hàng & Thu hồi/Hoán đổi IMEI (RMA - CN 39)
CREATE TABLE rma_requests (
    id                      BIGSERIAL PRIMARY KEY,
    rma_code                VARCHAR(40) NOT NULL UNIQUE,
    order_id                BIGINT NOT NULL REFERENCES orders(id) ON DELETE RESTRICT,
    order_item_id           BIGINT NOT NULL REFERENCES order_items(id) ON DELETE RESTRICT,
    user_id                 BIGINT REFERENCES users(id) ON DELETE SET NULL,
    store_id                BIGINT NOT NULL REFERENCES stores(id) ON DELETE RESTRICT,
    handled_by_staff_id     BIGINT NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    rma_type                VARCHAR(30) NOT NULL,
    returned_sku_id         BIGINT NOT NULL REFERENCES product_skus(id) ON DELETE RESTRICT,
    returned_serial_id      BIGINT REFERENCES product_serials(id) ON DELETE RESTRICT,
    defect_reason           TEXT NOT NULL,
    technical_assessment    TEXT,
    replacement_sku_id      BIGINT REFERENCES product_skus(id) ON DELETE RESTRICT,
    replacement_serial_id   BIGINT REFERENCES product_serials(id) ON DELETE RESTRICT,
    price_difference_amount NUMERIC(15, 2) NOT NULL DEFAULT 0,
    refund_amount           NUMERIC(15, 2) NOT NULL DEFAULT 0,
    status                  VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    completed_at            TIMESTAMPTZ,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_rma_type CHECK (
        rma_type IN ('EXCHANGE_SAME_SKU', 'EXCHANGE_OTHER_SKU', 'RETURN_REFUND')
    ),
    CONSTRAINT chk_rma_status CHECK (
        status IN ('PENDING', 'APPROVED', 'COMPLETED', 'REJECTED', 'CANCELLED')
    )
);

CREATE INDEX idx_rma_requests_order ON rma_requests (order_id);
CREATE INDEX idx_rma_requests_user ON rma_requests (user_id);

-- ============================================================================
-- PHÂN HỆ 8: ĐÁNH GIÁ SẢN PHẨM CHỐNG SPAM & THÔNG BÁO ĐẨY PWA WEB PUSH
-- (CN 31, CN 32, CN 33, CN 34 & PWA Phase 3)
-- ============================================================================

-- 8.1. Bảng Đánh giá & Nhận xét Sản phẩm Đã Mua (CN 31, CN 32, CN 33, CN 34, Mục 4.3)
CREATE TABLE product_reviews (
    id                      BIGSERIAL PRIMARY KEY,
    product_id              BIGINT NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    sku_id                  BIGINT NOT NULL REFERENCES product_skus(id) ON DELETE CASCADE,
    user_id                 BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    order_id                BIGINT NOT NULL REFERENCES orders(id) ON DELETE RESTRICT,
    order_item_id           BIGINT NOT NULL REFERENCES order_items(id) ON DELETE RESTRICT,
    rating                  SMALLINT NOT NULL CHECK (rating BETWEEN 1 AND 5),
    content                 TEXT NOT NULL,
    is_verified_purchase    BOOLEAN NOT NULL DEFAULT TRUE,
    is_edited               BOOLEAN NOT NULL DEFAULT FALSE,
    edit_count              SMALLINT NOT NULL DEFAULT 0 CHECK (edit_count >= 0 AND edit_count <= 1),
    helpful_count           INT NOT NULL DEFAULT 0,
    reported_count          INT NOT NULL DEFAULT 0 CHECK (reported_count >= 0),
    moderation_status       VARCHAR(20) NOT NULL DEFAULT 'APPROVED',
    moderated_by_admin_id   BIGINT REFERENCES users(id) ON DELETE SET NULL,
    moderation_reason       VARCHAR(255),
    moderated_at            TIMESTAMPTZ,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_review_user_order_item UNIQUE (user_id, order_item_id),
    CONSTRAINT chk_review_moderation_status CHECK (
        moderation_status IN ('PENDING', 'APPROVED', 'HIDDEN')
    )
);

CREATE INDEX idx_reviews_product_status_rating ON product_reviews (product_id, moderation_status, rating, created_at DESC);

-- 8.2. Bảng Hình ảnh / Video Thực tế Đính kèm Đánh giá (CN 31, CN 32)
CREATE TABLE product_review_media (
    id                      BIGSERIAL PRIMARY KEY,
    review_id               BIGINT NOT NULL REFERENCES product_reviews(id) ON DELETE CASCADE,
    media_type              VARCHAR(15) NOT NULL DEFAULT 'IMAGE',
    media_url               VARCHAR(500) NOT NULL,
    thumbnail_url           VARCHAR(500),
    display_order           SMALLINT NOT NULL DEFAULT 0,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_review_media_type CHECK (media_type IN ('IMAGE', 'VIDEO'))
);

-- 8.3. Bảng Đăng ký Nhận Thông báo Đẩy PWA Web Push & Lịch sử Thông báo (Phase 3 & CN 29)
CREATE TABLE pwa_push_subscriptions (
    id                      BIGSERIAL PRIMARY KEY,
    user_id                 BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    endpoint                TEXT NOT NULL UNIQUE,
    p256dh_key              VARCHAR(255) NOT NULL,
    auth_key                VARCHAR(255) NOT NULL,
    user_agent              VARCHAR(300),
    is_active               BOOLEAN NOT NULL DEFAULT TRUE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE user_notifications (
    id                      BIGSERIAL PRIMARY KEY,
    user_id                 BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    notification_type       VARCHAR(40) NOT NULL,
    title                   VARCHAR(200) NOT NULL,
    body                    TEXT NOT NULL,
    deep_link_url           VARCHAR(500),
    is_read                 BOOLEAN NOT NULL DEFAULT FALSE,
    read_at                 TIMESTAMPTZ,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_notifications_user_unread ON user_notifications (user_id, is_read, created_at DESC);


-- ============================================================================
-- FLYWAY MIGRATION V3: TRIGGERS & BUSINESS VIEWS
-- Database: mobile_store_db (PostgreSQL 15+ / 17)
-- Mục đích: Tự động hóa tính điểm Rating, chống spam đánh giá chưa mua hàng,
--           cập nhật updated_at và tạo 3 Views tra cứu Bảo hành / Customer 360 / KPI O2O.
-- ============================================================================

-- 1. Trigger tự động tính lại điểm Rating sao trung bình của Sản phẩm khi Thêm/Sửa/Xóa/Ẩn Đánh giá
-- Phục vụ: CN 31, CN 32, CN 33, CN 34
CREATE OR REPLACE FUNCTION fn_recalculate_product_rating()
RETURNS TRIGGER AS $$
DECLARE
    v_product_id BIGINT;
BEGIN
    v_product_id := COALESCE(NEW.product_id, OLD.product_id);

    UPDATE products
    SET
        rating_avg = COALESCE((
            SELECT ROUND(AVG(rating)::numeric, 2)
            FROM product_reviews
            WHERE product_id = v_product_id AND moderation_status = 'APPROVED'
        ), 0.00),
        rating_count = (
            SELECT COUNT(*)
            FROM product_reviews
            WHERE product_id = v_product_id AND moderation_status = 'APPROVED'
        ),
        updated_at = CURRENT_TIMESTAMP
    WHERE id = v_product_id;

    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_product_reviews_rating_sync
AFTER INSERT OR UPDATE OR DELETE ON product_reviews
FOR EACH ROW EXECUTE FUNCTION fn_recalculate_product_rating();

-- 2. Trigger kiểm tra điều kiện cứng: Đơn hàng phải ở trạng thái COMPLETED mới được gửi đánh giá
-- Phục vụ: CN 32 (Đánh giá Sản phẩm Đã Mua - Chống Spam)
CREATE OR REPLACE FUNCTION fn_validate_verified_purchase_review()
RETURNS TRIGGER AS $$
DECLARE
    v_order_status VARCHAR(30);
    v_order_user_id BIGINT;
BEGIN
    SELECT order_status, user_id
    INTO v_order_status, v_order_user_id
    FROM orders
    WHERE id = NEW.order_id;

    IF v_order_status IS DISTINCT FROM 'COMPLETED' THEN
        RAISE EXCEPTION 'Chỉ đơn hàng đã hoàn tất (COMPLETED) mới được phép đánh giá sản phẩm (CN 32).';
    END IF;

    IF v_order_user_id IS DISTINCT FROM NEW.user_id THEN
        RAISE EXCEPTION 'Tài khoản đánh giá không khớp với chủ sở hữu đơn hàng (CN 32).';
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_validate_review_before_insert
BEFORE INSERT ON product_reviews
FOR EACH ROW EXECUTE FUNCTION fn_validate_verified_purchase_review();

-- 3. Gắn Trigger tự động cập nhật updated_at cho toàn bộ 26 bảng có cột updated_at
DO $$
DECLARE
    t_name TEXT;
BEGIN
    FOREACH t_name IN ARRAY ARRAY[
        'stores', 'geocoding_cache', 'users', 'user_addresses', 'system_configs',
        'categories', 'brands', 'products', 'product_skus', 'cross_sell_combos',
        'store_inventories', 'suppliers', 'goods_receipts', 'product_serials',
        'stock_transfers', 'carts', 'cart_items', 'vouchers', 'flash_sale_campaigns',
        'orders', 'payment_transactions', 'shipments', 'vat_invoices',
        'rma_requests', 'product_reviews', 'pwa_push_subscriptions'
    ]
    LOOP
        EXECUTE format(
            'CREATE TRIGGER trg_%I_updated_at BEFORE UPDATE ON %I FOR EACH ROW EXECUTE FUNCTION fn_trigger_set_updated_at();',
            t_name, t_name
        );
    END LOOP;
END;
$$;

-- 4. View Tra cứu Bảo hành Điện tử Công khai 24/7 theo 15 số IMEI hoặc SĐT mua hàng (CN 12, CN 39)
CREATE OR REPLACE VIEW vw_electronic_warranty_lookup AS
SELECT
    ps.serial_number AS imei_or_serial,
    p.name AS product_name,
    psku.sku_code,
    psku.name AS variant_name,
    psku.variant_attributes,
    s.name AS sold_store_name,
    s.address AS sold_store_address,
    ps.customer_phone,
    ps.customer_name,
    ps.sold_at,
    ps.warranty_activated_at,
    ps.warranty_expires_at,
    ps.status AS serial_lifecycle_status,
    ps.replaced_by_serial_id,
    ps_new.serial_number AS replaced_by_imei,
    CASE
        WHEN ps.warranty_status = 'VOIDED_BY_RMA' THEN 'VOIDED_BY_RMA'
        WHEN ps.warranty_expires_at IS NOT NULL AND ps.warranty_expires_at < CURRENT_TIMESTAMP THEN 'EXPIRED'
        ELSE ps.warranty_status
    END AS effective_warranty_status,
    GREATEST(0, EXTRACT(DAY FROM (ps.warranty_expires_at - CURRENT_TIMESTAMP))::INT) AS remaining_warranty_days
FROM product_serials ps
JOIN product_skus psku ON psku.id = ps.sku_id
JOIN products p ON p.id = psku.product_id
LEFT JOIN stores s ON s.id = ps.sold_store_id
LEFT JOIN product_serials ps_new ON ps_new.id = ps.replaced_by_serial_id
WHERE ps.status IN ('SOLD', 'RETURNED_DEFECTIVE');

-- 5. View Hồ sơ Khách hàng 360 Độ (Customer 360 - CN 35)
CREATE OR REPLACE VIEW vw_customer_360_summary AS
SELECT
    u.id AS user_id,
    u.full_name,
    u.phone_number,
    u.email,
    lt.tier_code AS loyalty_tier_code,
    lt.name AS loyalty_tier_name,
    u.loyalty_points,
    u.lifetime_spend,
    u.annual_spend,
    u.completed_orders_count,
    u.cancelled_orders_count,
    CASE
        WHEN (u.completed_orders_count + u.cancelled_orders_count) > 0
        THEN ROUND((u.cancelled_orders_count::numeric * 100.0) / (u.completed_orders_count + u.cancelled_orders_count), 2)
        ELSE 0.00
    END AS cancel_rate_percent,
    (
        SELECT COUNT(*)
        FROM product_serials ps
        WHERE ps.sold_to_user_id = u.id AND ps.status = 'SOLD'
    ) AS owned_devices_count,
    u.customer_tags,
    u.internal_care_notes,
    u.created_at AS member_since
FROM users u
LEFT JOIN loyalty_tiers lt ON lt.id = u.loyalty_tier_id
WHERE u.role = 'CUSTOMER';

-- 6. View Báo cáo KPI & Phân bổ Doanh thu Thuần Chuỗi O2O theo Chi nhánh (CN 36, CN 39)
-- Bao gồm cả đơn PAID và PARTIALLY_REFUNDED, tự động trừ số tiền hoàn trả một phần (refunded_amount)
CREATE OR REPLACE VIEW vw_o2o_branch_revenue_attribution AS
SELECT
    s.id AS store_id,
    s.code AS store_code,
    s.name AS store_name,
    o.order_channel,
    DATE_TRUNC('day', o.completed_at) AS report_date,
    COUNT(o.id) AS completed_orders_count,
    SUM(o.total_amount) AS gross_revenue,
    SUM(o.refunded_amount) AS total_refunded_amount,
    SUM(o.total_amount - o.refunded_amount) AS realized_revenue,
    ROUND(AVG(o.total_amount - o.refunded_amount), 2) AS average_order_value_aov
FROM orders o
JOIN stores s ON s.id = o.store_id
WHERE o.order_status = 'COMPLETED'
  AND o.payment_status IN ('PAID', 'PARTIALLY_REFUNDED')
  AND o.is_split_parent = FALSE
GROUP BY s.id, s.code, s.name, o.order_channel, DATE_TRUNC('day', o.completed_at);
