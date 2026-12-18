-- ============================================================================
-- KHỞI TẠO DATABASE: mobile_store_db
-- Thực thi file này bằng tài khoản superuser (postgres) trước khi chạy ứng dụng
-- Lệnh chạy: psql -U postgres -f database/00_create_database.sql
-- ============================================================================

SELECT 'CREATE DATABASE mobile_store_db WITH ENCODING ''UTF8'' TEMPLATE template0'
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'mobile_store_db')\gexec

COMMENT ON DATABASE mobile_store_db IS 'CSDL Hệ thống Thương mại Điện tử Bán lẻ Điện thoại & Phụ kiện Đa Chi nhánh (Omnichannel O2O)';
