import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  Ban,
  Clock,
  Copy,
  Loader2,
  ShieldCheck,
} from 'lucide-react';
import { Order } from '@/types/models';
import { posAndInventoryService } from '@/services/posAndInventoryService';
import { getApiErrorMessage } from '@/services/apiClient';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { useUiStore } from '@/store/useUiStore';
import { formatCurrencyVnd } from '@/utils/formatters';

interface PosVietQrWaitingModalProps {
  order: Order | null;
  onPaymentConfirmed: (completedOrder: Order) => void;
  onOrderCancelled: () => void;
}

function buildVietQrIoFallbackUrl(
  bankId?: string,
  accountNo?: string,
  accountName?: string,
  amount?: number,
  content?: string
): string | null {
  if (!bankId || !accountNo) return null;
  const vnd = Math.round(amount || 0);
  const info = encodeURIComponent(content || '');
  const name = encodeURIComponent(accountName || '');
  return `https://img.vietqr.io/image/${bankId.trim()}-${accountNo.trim()}-compact2.png?amount=${vnd}&addInfo=${info}&accountName=${name}`;
}

function formatRemainingMmSs(remainingMs: number): string {
  const totalSec = Math.max(0, Math.floor(remainingMs / 1000));
  const mins = Math.floor(totalSec / 60);
  const secs = totalSec % 60;
  return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
}

export const PosVietQrWaitingModal: React.FC<PosVietQrWaitingModalProps> = ({
  order,
  onPaymentConfirmed,
  onOrderCancelled,
}) => {
  const showToast = useUiStore((s) => s.showToast);

  const [liveOrder, setLiveOrder] = useState<Order | null>(order);
  const [nowMs, setNowMs] = useState<number>(() => Date.now());
  const [qrFallbackUsed, setQrFallbackUsed] = useState(false);
  const [cancelling, setCancelling] = useState(false);
  const confirmedRef = useRef<number | null>(null);

  useEffect(() => {
    setLiveOrder(order);
    setQrFallbackUsed(false);
    setCancelling(false);
    setNowMs(Date.now());
  }, [order]);

  const activeOrder = liveOrder ?? order;
  const info = activeOrder?.paymentInfo;

  const expiresAtMs = useMemo(() => {
    const iso = info?.expiresAt || activeOrder?.paymentExpiresAt;
    if (!iso) return null;
    const parsed = Date.parse(iso);
    return Number.isNaN(parsed) ? null : parsed;
  }, [info?.expiresAt, activeOrder?.paymentExpiresAt]);

  const remainingMs = expiresAtMs !== null ? expiresAtMs - nowMs : null;
  const isCancelled = activeOrder?.orderStatus === 'CANCELLED';
  const isExpired = isCancelled || (remainingMs !== null && remainingMs <= 0);

  useEffect(() => {
    if (!activeOrder || isCancelled) return;
    const timer = window.setInterval(() => {
      setNowMs(Date.now());
    }, 1000);
    return () => window.clearInterval(timer);
  }, [activeOrder, isCancelled]);

  useEffect(() => {
    if (!activeOrder || isCancelled) return;

    let stopped = false;
    const poll = async () => {
      try {
        const latest = await posAndInventoryService.getPosOrderDetail(activeOrder.id);
        if (stopped) return;
        setLiveOrder(latest);

        if (
          latest.paymentStatus === 'PAID' &&
          latest.orderStatus === 'COMPLETED' &&
          confirmedRef.current !== latest.id
        ) {
          confirmedRef.current = latest.id;
          showToast(
            `Đã nhận chuyển khoản tự động cho hóa đơn ${latest.orderCode}!`,
            'success'
          );
          onPaymentConfirmed(latest);
        }
      } catch {
        // Bỏ qua lỗi mạng tạm thời trong chu kỳ polling
      }
    };

    const interval = window.setInterval(poll, 2500);
    return () => {
      stopped = true;
      window.clearInterval(interval);
    };
  }, [activeOrder?.id, isCancelled, onPaymentConfirmed, showToast]);

  if (!activeOrder || !info) return null;

  const transferContent = info.transferContent || activeOrder.orderCode;
  const primaryQrUrl = info.vietqrImageUrl || null;
  const fallbackQrUrl = buildVietQrIoFallbackUrl(
    info.bankId,
    info.bankAccountNo,
    info.bankAccountName,
    activeOrder.totalAmount,
    transferContent
  );
  const effectiveQrUrl = qrFallbackUsed ? fallbackQrUrl : primaryQrUrl;

  const copyText = (text: string, label: string) => {
    navigator.clipboard?.writeText(text);
    showToast(`Đã sao chép ${label}.`, 'info');
  };

  const handleCancelSession = async () => {
    setCancelling(true);
    try {
      await posAndInventoryService.cancelPendingPosOrder(
        activeOrder.id,
        'Thu ngân hủy phiên chờ quét mã VietQR tại quầy POS'
      );
      showToast(
        `Đã hủy phiên chờ QR (${activeOrder.orderCode}) và hoàn trả tồn kho / IMEI.`,
        'info'
      );
      onOrderCancelled();
    } catch (err) {
      showToast(
        getApiErrorMessage(err, 'Không thể hủy phiên chờ thanh toán.'),
        'warning'
      );
    } finally {
      setCancelling(false);
    }
  };

  return (
    <Modal
      isOpen={Boolean(activeOrder)}
      onClose={() => {
        if (isExpired) {
          onOrderCancelled();
        }
      }}
      title="Chờ khách quét mã VietQR tại quầy"
      subtitle={`Hóa đơn tạm giữ: ${activeOrder.orderCode} • ${activeOrder.storeName}`}
      size="md"
      footer={
        isExpired ? (
          <Button variant="primary" onClick={onOrderCancelled}>
            Đóng & Quay lại quầy
          </Button>
        ) : (
          <Button
            variant="outline"
            isLoading={cancelling}
            leftIcon={<Ban className="w-4 h-4 text-danger" />}
            onClick={handleCancelSession}
          >
            Hủy giao dịch QR (nhả tồn & IMEI)
          </Button>
        )
      }
    >
      <div className="space-y-4">
        {isExpired ? (
          <div className="rounded-2xl border border-warning/40 bg-warning-tint/60 p-4 flex items-start gap-3 text-caption">
            <AlertTriangle className="w-5 h-5 text-warning shrink-0 mt-0.5" />
            <div className="space-y-1">
              <div className="font-bold text-fg">
                Phiên chờ thanh toán QR tại quầy đã hết hạn hoặc bị hủy
              </div>
              <p className="m-0 text-fg-muted">
                Tồn kho và mã IMEI đã được giải phóng về cửa hàng. Vui lòng tạo lại
                phiên mới nếu khách hàng tiếp tục thanh toán.
              </p>
            </div>
          </div>
        ) : (
          <>
            <div className="rounded-2xl border border-accent-strong/30 bg-accent-tint/60 px-3.5 py-2.5 flex items-center justify-between gap-2 text-caption">
              <div className="flex items-center gap-2 text-fg font-semibold">
                <Loader2 className="w-4 h-4 text-accent-strong animate-spin shrink-0" />
                <span>Tự động xuất hóa đơn ngay khi nhận đủ tiền chuyển khoản</span>
              </div>
              {remainingMs !== null && (
                <div className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-container border border-line mono font-bold text-danger shrink-0">
                  <Clock className="w-3.5 h-3.5" />
                  <span>{formatRemainingMmSs(remainingMs)}</span>
                </div>
              )}
            </div>

            {effectiveQrUrl && (
              <div className="rounded-2xl border border-line bg-white p-4 flex flex-col items-center justify-center">
                <img
                  src={effectiveQrUrl}
                  alt="Mã QR thanh toán tại quầy"
                  className="w-64 h-64 object-contain"
                  onError={() => {
                    if (!qrFallbackUsed && fallbackQrUrl && fallbackQrUrl !== primaryQrUrl) {
                      setQrFallbackUsed(true);
                    }
                  }}
                />
              </div>
            )}
          </>
        )}

        <div className="rounded-2xl border border-line bg-muted/40 p-4 space-y-2.5 text-caption">
          <div className="flex items-center justify-between gap-2">
            <span className="text-fg-muted">Khách hàng</span>
            <strong className="text-fg">
              {activeOrder.customerName} ({activeOrder.customerPhone})
            </strong>
          </div>
          <div className="flex items-center justify-between gap-2">
            <span className="text-fg-muted">Ngân hàng / Tài khoản nhận</span>
            <div className="inline-flex items-center gap-1.5">
              <strong className="mono text-fg">
                {info.bankId} • {info.bankAccountNo}
              </strong>
              {info.bankAccountNo && (
                <button
                  type="button"
                  onClick={() => copyText(info.bankAccountNo!, 'số tài khoản')}
                  className="p-1 rounded-md hover:bg-hover text-accent-strong cursor-pointer"
                >
                  <Copy className="w-3.5 h-3.5" />
                </button>
              )}
            </div>
          </div>
          <div className="flex items-center justify-between gap-2">
            <span className="text-fg-muted">Số tiền cần chuyển chính xác</span>
            <strong className="mono text-danger text-meta">
              {formatCurrencyVnd(activeOrder.totalAmount)}
            </strong>
          </div>
          <div className="flex items-center justify-between gap-2">
            <span className="text-fg-muted">Nội dung bắt buộc</span>
            <div className="inline-flex items-center gap-1.5">
              <strong className="mono text-accent-strong">
                {transferContent}
              </strong>
              <button
                type="button"
                onClick={() => copyText(transferContent, 'nội dung chuyển khoản')}
                className="p-1 rounded-md hover:bg-hover text-accent-strong cursor-pointer"
              >
                <Copy className="w-3.5 h-3.5" />
              </button>
            </div>
          </div>
        </div>

        <div className="rounded-xl bg-muted/60 border border-line px-3 py-2 flex items-start gap-2 text-[11.5px] text-fg-muted">
          <ShieldCheck className="w-4 h-4 text-accent-strong shrink-0 mt-0.5" />
          <span>
            Hóa đơn tại quầy chỉ được hoàn tất và kích hoạt bảo hành tự động khi hệ
            thống nhận được xác nhận biến động số dư khớp chính xác số tiền trên.
          </span>
        </div>
      </div>
    </Modal>
  );
};
