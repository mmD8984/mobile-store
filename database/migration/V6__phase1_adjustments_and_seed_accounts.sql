-- ============================================================================
-- FLYWAY MIGRATION V6: PHASE 1 CORE MVP ENHANCEMENTS & INITIAL RBAC ACCOUNTS
-- Database: mobile_store_db (PostgreSQL 15+ / 17)
-- Muc dich:
--   1. Mo rong rang buoc chk_inv_tx_type cua inventory_transactions de ho tro
--      dieu chinh kiem ke kho (STOCKTAKE_ADJUST - CN 20, CN 37).
--   2. Khoi tao an toan tai khoan quan tri vien he thong (ADMIN) va nhan vien
--      chi nhanh (STAFF gan store_id) de phuc vu van hanh & kiem thu RBAC
--      (CN 01 Buoc 11, CN 03, CN 18), bao toan 100% du lieu nguoi dung hien co.
-- ============================================================================

BEGIN;

-- 1. Cập nhật ràng buộc CHECK của inventory_transactions bổ sung STOCKTAKE_ADJUST (CN 20, CN 37)
ALTER TABLE inventory_transactions
    DROP CONSTRAINT IF EXISTS chk_inv_tx_type;

ALTER TABLE inventory_transactions
    ADD CONSTRAINT chk_inv_tx_type CHECK (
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
    );

-- 2. Đồng bộ sequence id của bảng users trước khi chèn tài khoản nhân sự khởi tạo
SELECT setval(
    pg_get_serial_sequence('users', 'id'),
    GREATEST(COALESCE((SELECT MAX(id) FROM users), 1), 1),
    true
);

-- 3. Khởi tạo tài khoản ADMIN & STAFF mẫu theo 2 kênh độc lập (SĐT OTP & Email Google)
--    Không ghi đè bất kỳ tài khoản nào đang tồn tại (ON CONFLICT DO NOTHING)
INSERT INTO users (
    phone_number, is_phone_verified, email, is_email_verified, google_sub,
    full_name, role, employee_code, job_title, store_id, status, token_version
)
VALUES
    -- Quản trị viên toàn chuỗi (Đăng nhập SĐT OTP: 0901000001)
    ('0901000001', TRUE, NULL, FALSE, NULL,
     'Trần Quản Trị Hệ Thống', 'ADMIN', 'EMP-ADMIN-01', 'Quản trị viên hệ thống', NULL, 'ACTIVE', 1),
    -- Kế toán toàn chuỗi (Đăng nhập SĐT OTP: 0901000002)
    ('0901000002', TRUE, NULL, FALSE, NULL,
     'Lê Kế Toán Chuỗi', 'ADMIN', 'EMP-ACC-01', 'Kế toán toàn chuỗi', NULL, 'ACTIVE', 1),
    -- Nhân viên Showroom Quận 1 - Kho Tổng (Đăng nhập SĐT OTP: 0902000001)
    ('0902000001', TRUE, NULL, FALSE, NULL,
     'Nguyễn Văn Hùng (NV Quận 1)', 'STAFF', 'EMP-SR1-01', 'Nhân viên bán hàng & POS',
     (SELECT id FROM stores WHERE code = 'SR-HCM-Q1'), 'ACTIVE', 1),
    -- Thủ kho Showroom Quận 3 (Đăng nhập SĐT OTP: 0902000002)
    ('0902000002', TRUE, NULL, FALSE, NULL,
     'Phạm Minh Khoa (Thủ kho Quận 3)', 'STAFF', 'EMP-SR2-01', 'Thủ kho chi nhánh',
     (SELECT id FROM stores WHERE code = 'SR-HCM-Q3'), 'ACTIVE', 1),
    -- Nhân viên Showroom Cầu Giấy Hà Nội (Đăng nhập SĐT OTP: 0902000003)
    ('0902000003', TRUE, NULL, FALSE, NULL,
     'Hoàng Thu Trang (NV Cầu Giấy)', 'STAFF', 'EMP-SR3-01', 'Quản lý showroom',
     (SELECT id FROM stores WHERE code = 'SR-HN-CG'), 'ACTIVE', 1)
ON CONFLICT DO NOTHING;

-- 4. Ghi lịch sử phân công chi nhánh ban đầu cho các nhân viên STAFF mới tạo (CN 18)
INSERT INTO staff_branch_assignments (staff_user_id, from_store_id, to_store_id, assigned_by_admin_id, reason)
SELECT
    u.id,
    NULL,
    u.store_id,
    (SELECT id FROM users WHERE employee_code = 'EMP-ADMIN-01' LIMIT 1),
    'Phân công chi nhánh khởi tạo hệ thống'
FROM users u
WHERE u.role = 'STAFF'
  AND u.store_id IS NOT NULL
  AND EXISTS (SELECT 1 FROM users WHERE employee_code = 'EMP-ADMIN-01')
  AND NOT EXISTS (
      SELECT 1 FROM staff_branch_assignments sba WHERE sba.staff_user_id = u.id
  );

COMMIT;
