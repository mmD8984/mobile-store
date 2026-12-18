-- ============================================================================
-- FLYWAY MIGRATION V13: RESTRICT PAYMENT METHODS TO SEPAY VIETQR & CASH/COD,
--                       PURGE NON-COMPLIANT GATEWAY ORDERS, AND RESTORE STOCK
-- Database: mobile_store_db (PostgreSQL 15+ / 17)
-- ============================================================================

-- 1. Xac dinh tap don hang phuong thuc thanh toan cu (ngoai COD, VIETQR, CASH)
--    bao gom ca cac don con (split sub-orders) neu co tham chieu parent_order_id.
DROP TABLE IF EXISTS tmp_v13_target_orders;
CREATE TEMP TABLE tmp_v13_target_orders ON COMMIT DROP AS
WITH RECURSIVE target_order_tree AS (
    SELECT o.id
    FROM orders o
    WHERE o.payment_method NOT IN ('COD', 'VIETQR', 'CASH')
       OR (o.actual_payment_method IS NOT NULL AND o.actual_payment_method NOT IN ('CASH', 'BANK_TRANSFER'))
    UNION
    SELECT child.id
    FROM orders child
    JOIN target_order_tree parent_tree ON child.parent_order_id = parent_tree.id
)
SELECT o.*
FROM orders o
JOIN target_order_tree t ON t.id = o.id;

DROP TABLE IF EXISTS tmp_v13_target_rmas;
CREATE TEMP TABLE tmp_v13_target_rmas ON COMMIT DROP AS
SELECT r.*
FROM rma_requests r
JOIN tmp_v13_target_orders o ON o.id = r.order_id;

-- 2. Hoan tra chinh xac ton kho vat ly (quantity) va ton giu cho (reserved_quantity)
--    theo bien dong thuc te tren bang inventory_transactions cua cac don va phieu RMA bi xoa.
--    (Khong hoan trung lap cho don da CANCELLED vi ORDER_RELEASE_RESERVE da triet tieu +1/-1).
WITH net_stock_deltas AS (
    SELECT
        it.store_id,
        it.sku_id,
        SUM(it.quantity_change)::INT       AS net_qty_change,
        SUM(it.reserved_change)::INT       AS net_reserved_change,
        SUM(it.transfer_hold_change)::INT  AS net_transfer_hold_change
    FROM inventory_transactions it
    WHERE (
        it.reference_type = 'ORDER'
        AND it.reference_id IN (SELECT id FROM tmp_v13_target_orders)
    )
    OR (
        it.reference_type = 'RMA'
        AND (
            it.reference_id IN (SELECT id FROM tmp_v13_target_orders)
            OR it.reference_id IN (SELECT id FROM tmp_v13_target_rmas)
        )
    )
    GROUP BY it.store_id, it.sku_id
)
UPDATE store_inventories si
SET
    quantity               = GREATEST(0, si.quantity - nsd.net_qty_change),
    reserved_quantity      = GREATEST(0, si.reserved_quantity - nsd.net_reserved_change),
    transfer_hold_quantity = GREATEST(0, si.transfer_hold_quantity - nsd.net_transfer_hold_change)
FROM net_stock_deltas nsd
WHERE si.store_id = nsd.store_id
  AND si.sku_id   = nsd.sku_id
  AND (
      nsd.net_qty_change <> 0
      OR nsd.net_reserved_change <> 0
      OR nsd.net_transfer_hold_change <> 0
  );

-- 3. Khoi phuc toan bo IMEI / Serial gan voi cac don va phieu RMA bi xoa ve trang thai IN_STOCK
--    tai dung chi nhanh xuat ban ban dau (dam bao bat bien store_inventories <-> product_serials).
WITH target_serials AS (
    SELECT DISTINCT ON (s.serial_id)
        s.serial_id,
        s.restore_store_id
    FROM (
        SELECT ois.serial_id, o.store_id AS restore_store_id
        FROM order_item_serials ois
        JOIN tmp_v13_target_orders o ON o.id = ois.order_id
        UNION ALL
        SELECT ois.replaced_by_serial_id AS serial_id, o.store_id AS restore_store_id
        FROM order_item_serials ois
        JOIN tmp_v13_target_orders o ON o.id = ois.order_id
        WHERE ois.replaced_by_serial_id IS NOT NULL
        UNION ALL
        SELECT r.returned_serial_id AS serial_id, r.store_id AS restore_store_id
        FROM tmp_v13_target_rmas r
        WHERE r.returned_serial_id IS NOT NULL
        UNION ALL
        SELECT r.replacement_serial_id AS serial_id, r.store_id AS restore_store_id
        FROM tmp_v13_target_rmas r
        WHERE r.replacement_serial_id IS NOT NULL
    ) s
    WHERE s.serial_id IS NOT NULL
)
UPDATE product_serials ps
SET
    current_store_id      = COALESCE(ps.current_store_id, ps.sold_store_id, ts.restore_store_id),
    status                = 'IN_STOCK',
    sold_store_id         = NULL,
    sold_to_user_id       = NULL,
    customer_phone        = NULL,
    customer_name         = NULL,
    sold_at               = NULL,
    warranty_activated_at = NULL,
    warranty_expires_at   = NULL,
    warranty_status       = 'NOT_ACTIVATED',
    replaced_by_serial_id = NULL,
    note                  = NULL
FROM target_serials ts
WHERE ps.id = ts.serial_id
  AND NOT EXISTS (
      SELECT 1
      FROM order_item_serials ois_other
      WHERE ois_other.serial_id = ps.id
        AND ois_other.order_id NOT IN (SELECT id FROM tmp_v13_target_orders)
  );

-- 4. Hoan luot su dung Voucher (used_count) doi voi cac ban ghi voucher_usages dang APPLIED.
WITH voucher_restore_counts AS (
    SELECT
        vu.voucher_id,
        COUNT(*)::INT AS applied_count
    FROM voucher_usages vu
    WHERE vu.order_id IN (SELECT id FROM tmp_v13_target_orders)
      AND vu.status = 'APPLIED'
    GROUP BY vu.voucher_id
)
UPDATE vouchers v
SET used_count = GREATEST(0, v.used_count - vrc.applied_count)
FROM voucher_restore_counts vrc
WHERE v.id = vrc.voucher_id;

-- 5. Hoan tác diem thuong Loyalty, tong chi tieu (annual_spend / lifetime_spend),
--    bo dem don hang va tinh lai hang thanh vien (loyalty_tier_id) cho khach hang bi anh huong.
DROP TABLE IF EXISTS tmp_v13_deleted_loyalty_tx;
CREATE TEMP TABLE tmp_v13_deleted_loyalty_tx ON COMMIT DROP AS
SELECT lpt.*
FROM loyalty_point_transactions lpt
WHERE lpt.order_id IN (SELECT id FROM tmp_v13_target_orders);

DELETE FROM loyalty_point_transactions
WHERE id IN (SELECT id FROM tmp_v13_deleted_loyalty_tx);

-- Cap nhat lai cot balance_after tren cac giao dich diem con lai cua user bi anh huong
UPDATE loyalty_point_transactions lpt
SET balance_after = GREATEST(0, lpt.balance_after - adj.prior_deleted_delta)
FROM (
    SELECT
        rem.id AS tx_id,
        COALESCE(SUM(del.points_delta), 0)::INT AS prior_deleted_delta
    FROM loyalty_point_transactions rem
    JOIN tmp_v13_deleted_loyalty_tx del
      ON del.user_id = rem.user_id
     AND (del.created_at, del.id) < (rem.created_at, rem.id)
    GROUP BY rem.id
) adj
WHERE lpt.id = adj.tx_id
  AND adj.prior_deleted_delta <> 0;

WITH affected_users AS (
    SELECT DISTINCT user_id
    FROM tmp_v13_target_orders
    WHERE user_id IS NOT NULL
    UNION
    SELECT DISTINCT user_id
    FROM tmp_v13_deleted_loyalty_tx
),
order_spend_deltas AS (
    SELECT
        o.user_id,
        COALESCE(SUM(
            CASE
                WHEN o.is_split_parent = FALSE
                 AND o.order_status IN ('COMPLETED', 'RETURNED_RMA')
                 AND o.payment_status IN ('PAID', 'PARTIALLY_REFUNDED')
                THEN (o.total_amount - o.refunded_amount)
                ELSE 0
            END
        ), 0)::NUMERIC(15, 2) AS spend_to_reverse,
        COUNT(*) FILTER (
            WHERE o.is_split_parent = FALSE
              AND o.order_status IN ('COMPLETED', 'RETURNED_RMA')
        )::INT AS completed_to_reverse,
        COUNT(*) FILTER (
            WHERE o.is_split_parent = FALSE
              AND o.order_status = 'CANCELLED'
              AND o.cancelled_by_user_id IS NOT NULL
        )::INT AS cancelled_to_reverse
    FROM tmp_v13_target_orders o
    WHERE o.user_id IS NOT NULL
    GROUP BY o.user_id
),
loyalty_point_deltas AS (
    SELECT
        d.user_id,
        COALESCE(SUM(d.points_delta), 0)::INT AS points_to_reverse
    FROM tmp_v13_deleted_loyalty_tx d
    GROUP BY d.user_id
)
UPDATE users u
SET
    loyalty_points         = GREATEST(0, u.loyalty_points - COALESCE(lpd.points_to_reverse, 0)),
    annual_spend           = GREATEST(0, u.annual_spend - COALESCE(osd.spend_to_reverse, 0)),
    lifetime_spend         = GREATEST(0, u.lifetime_spend - COALESCE(osd.spend_to_reverse, 0)),
    completed_orders_count = GREATEST(0, u.completed_orders_count - COALESCE(osd.completed_to_reverse, 0)),
    cancelled_orders_count = GREATEST(0, u.cancelled_orders_count - COALESCE(osd.cancelled_to_reverse, 0))
FROM affected_users au
LEFT JOIN order_spend_deltas osd ON osd.user_id = au.user_id
LEFT JOIN loyalty_point_deltas lpd ON lpd.user_id = au.user_id
WHERE u.id = au.user_id;

UPDATE users u
SET loyalty_tier_id = (
    SELECT lt.id
    FROM loyalty_tiers lt
    WHERE lt.is_active = TRUE
      AND lt.min_annual_spend <= u.annual_spend
    ORDER BY lt.min_annual_spend DESC, lt.display_order DESC
    LIMIT 1
)
WHERE u.id IN (
    SELECT DISTINCT user_id FROM tmp_v13_target_orders WHERE user_id IS NOT NULL
    UNION
    SELECT DISTINCT user_id FROM tmp_v13_deleted_loyalty_tx
);

-- 6. Xoa cac ban ghi phu thuoc (bao gom cac bang ON DELETE RESTRICT va nhat ky kho / thong bao)
DELETE FROM inventory_transactions it
WHERE (
    it.reference_type = 'ORDER'
    AND it.reference_id IN (SELECT id FROM tmp_v13_target_orders)
)
OR (
    it.reference_type = 'RMA'
    AND (
        it.reference_id IN (SELECT id FROM tmp_v13_target_orders)
        OR it.reference_id IN (SELECT id FROM tmp_v13_target_rmas)
    )
);

DELETE FROM user_notifications un
WHERE EXISTS (
    SELECT 1
    FROM tmp_v13_target_orders o
    WHERE un.title ILIKE '%' || o.order_code || '%'
       OR un.body  ILIKE '%' || o.order_code || '%'
)
OR EXISTS (
    SELECT 1
    FROM tmp_v13_target_rmas r
    WHERE un.title ILIKE '%' || r.rma_code || '%'
       OR un.body  ILIKE '%' || r.rma_code || '%'
);

DELETE FROM sepay_webhook_events swe
WHERE swe.matched_order_id IN (SELECT id FROM tmp_v13_target_orders)
   OR swe.extracted_order_code IN (SELECT order_code FROM tmp_v13_target_orders);

DELETE FROM product_review_media prm
WHERE prm.review_id IN (
    SELECT pr.id
    FROM product_reviews pr
    WHERE pr.order_id IN (SELECT id FROM tmp_v13_target_orders)
);

DELETE FROM product_reviews pr
WHERE pr.order_id IN (SELECT id FROM tmp_v13_target_orders);

DELETE FROM vat_invoices vi
WHERE vi.order_id IN (SELECT id FROM tmp_v13_target_orders);

DELETE FROM rma_requests r
WHERE r.order_id IN (SELECT id FROM tmp_v13_target_orders);

-- Xoa cac giao dich thanh toan co payment_provider ngoai danh sach cho phep (neu con sot)
DELETE FROM payment_transactions pt
WHERE pt.order_id IN (SELECT id FROM tmp_v13_target_orders)
   OR pt.payment_provider NOT IN ('COD', 'VIETQR', 'SEPAY', 'CASH');

-- Xoa don con truoc, don cha sau de tuan thu FK orders_parent_order_id_fkey (ON DELETE RESTRICT)
DELETE FROM orders
WHERE id IN (SELECT id FROM tmp_v13_target_orders)
  AND parent_order_id IS NOT NULL;

DELETE FROM orders
WHERE id IN (SELECT id FROM tmp_v13_target_orders);

-- 7. Cap nhat mo ta tham so cau hinh thoi gian giu don thanh toan chuyen khoan SePay VietQR
UPDATE system_configs
SET description = 'Thời gian giữ đơn chờ thanh toán chuyển khoản SePay VietQR (15 phút - CN 13, 30)'
WHERE config_key = 'ONLINE_PAYMENT_TIMEOUT_MINUTES';

-- 8. Siet chat cac rang buoc CHECK tren bang orders va payment_transactions
ALTER TABLE orders
    DROP CONSTRAINT IF EXISTS chk_orders_payment_method;

ALTER TABLE orders
    ADD CONSTRAINT chk_orders_payment_method CHECK (
        payment_method IN ('COD', 'VIETQR', 'CASH')
    );

ALTER TABLE orders
    DROP CONSTRAINT IF EXISTS chk_orders_actual_payment_method;

ALTER TABLE orders
    ADD CONSTRAINT chk_orders_actual_payment_method CHECK (
        actual_payment_method IS NULL
        OR actual_payment_method IN ('CASH', 'BANK_TRANSFER')
    );

ALTER TABLE payment_transactions
    DROP CONSTRAINT IF EXISTS chk_payment_tx_provider;

ALTER TABLE payment_transactions
    ADD CONSTRAINT chk_payment_tx_provider CHECK (
        payment_provider IN ('COD', 'VIETQR', 'SEPAY', 'CASH')
    );

DROP TABLE IF EXISTS tmp_v13_deleted_loyalty_tx;
DROP TABLE IF EXISTS tmp_v13_target_rmas;
DROP TABLE IF EXISTS tmp_v13_target_orders;
