-- ============================================================================
-- FLYWAY MIGRATION V4.1: ALIGN INITIAL CATALOG SEQUENCES BEFORE V5..V10
-- Muc dich:
--   Dam bao khi cai moi tu database rong, cac sequence danh muc/thuong hieu/
--   san pham/SKU/dong may khop chinh xac voi he quy chieu ID ma cac migration
--   du lieu chuan hoa V8 va V10 tham chieu, khong can chinh sua V1..V10 da ap dung.
-- ============================================================================

SELECT setval(pg_get_serial_sequence('categories', 'id'), GREATEST(COALESCE((SELECT MAX(id) FROM categories), 1), 10), true);
SELECT setval(pg_get_serial_sequence('brands', 'id'), GREATEST(COALESCE((SELECT MAX(id) FROM brands), 1), 6), true);
SELECT setval(pg_get_serial_sequence('products', 'id'), GREATEST(COALESCE((SELECT MAX(id) FROM products), 1), 6), true);
SELECT setval(pg_get_serial_sequence('product_skus', 'id'), GREATEST(COALESCE((SELECT MAX(id) FROM product_skus), 1), 8), true);
SELECT setval(pg_get_serial_sequence('device_models', 'id'), GREATEST(COALESCE((SELECT MAX(id) FROM device_models), 1), 2), true);
