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
