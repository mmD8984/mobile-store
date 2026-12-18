-- ============================================================================
-- FLYWAY MIGRATION V12: CLICK & COLLECT PAY AT STORE (CASH / SEPAY VIETQR) & SEPAY AUDIT
-- Database: mobile_store_db (PostgreSQL 15+ / 17)
-- ============================================================================

-- 1. Bo sung thong tin hinh thuc thuc thu & nguoi xac nhan thu tien tren bang orders
ALTER TABLE orders
    ADD COLUMN IF NOT EXISTS actual_payment_method VARCHAR(30),
    ADD COLUMN IF NOT EXISTS payment_confirmed_by_user_id BIGINT REFERENCES users(id) ON DELETE SET NULL;

ALTER TABLE orders
    DROP CONSTRAINT IF EXISTS chk_orders_actual_payment_method;

ALTER TABLE orders
    ADD CONSTRAINT chk_orders_actual_payment_method CHECK (
        actual_payment_method IS NULL
        OR actual_payment_method IN ('CASH', 'BANK_TRANSFER', 'VNPAY', 'MOMO', 'ZALOPAY', 'CARD')
    );

-- Backfill an toan cho cac don da PAID truoc ban cap nhat (neu chua co actual_payment_method)
UPDATE orders
SET actual_payment_method = CASE
    WHEN payment_method = 'VIETQR' THEN 'BANK_TRANSFER'
    WHEN payment_method = 'CASH' THEN 'CASH'
    WHEN payment_method IN ('VNPAY', 'MOMO', 'ZALOPAY', 'CARD') THEN payment_method
    WHEN payment_method = 'COD' THEN 'CASH'
    ELSE NULL
END
WHERE payment_status = 'PAID'
  AND actual_payment_method IS NULL;

-- 2. Bang luu vet toan bo Webhook SePay da xac thuc (phuc vu doi soat & chong trung lap)
CREATE TABLE IF NOT EXISTS sepay_webhook_events (
    id                      BIGSERIAL PRIMARY KEY,
    gateway_transaction_id  VARCHAR(100) NOT NULL,
    sepay_id                VARCHAR(60),
    gateway_bank            VARCHAR(50),
    account_number          VARCHAR(50),
    sub_account             VARCHAR(50),
    transfer_type           VARCHAR(20),
    transfer_amount         NUMERIC(15, 2),
    transfer_content        TEXT,
    extracted_order_code    VARCHAR(40),
    matched_order_id        BIGINT REFERENCES orders(id) ON DELETE SET NULL,
    resolution              VARCHAR(60) NOT NULL,
    note                    TEXT,
    raw_payload             JSONB NOT NULL,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_sepay_events_gateway_tx
    ON sepay_webhook_events (gateway_transaction_id);

CREATE INDEX IF NOT EXISTS idx_sepay_events_order
    ON sepay_webhook_events (matched_order_id)
    WHERE matched_order_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_sepay_events_resolution
    ON sepay_webhook_events (resolution, created_at DESC);
