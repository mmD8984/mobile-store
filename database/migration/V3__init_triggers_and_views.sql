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
