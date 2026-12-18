import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  Clock,
  Copy,
  KeyRound,
  Loader2,
} from 'lucide-react';
import { Order } from '@/types/models';
import { orderService } from '@/services/orderService';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { useUiStore } from '@/store/useUiStore';
import {
  formatCurrencyVnd,
  formatDateTimeVi,
  getPaymentStatusDisplayLabel,
  isClickCollectPayAtStoreOrder,
} from '@/utils/formatters';

interface VietQrModalProps {
  order: Order | null;
  onClose: () => void;
  onGoToOrders?: () => void;
  onOrderPaid?: (paidOrder: Order) => void;
  fetchOrderDetail?: (orderId: number) => Promise<Order>;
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

export const VietQrModal: React.FC<VietQrModalProps> = ({
  order,
  onClose,
  onGoToOrders,
  onOrderPaid,
  fetchOrderDetail,
}) => {
  const showToast = useUiStore((s) => s.showToast);

  const [liveOrder, setLiveOrder] = useState<Order | null>(order);
  const [nowMs, setNowMs] = useState<number>(() => Date.now());
  const [qrFallbackUsed, setQrFallbackUsed] = useState(false);
  const notifiedPaidRef = useRef<number | null>(null);

  useEffect(() => {
    setLiveOrder(order);
    setQrFallbackUsed(false);
    setNowMs(Date.now());
    if (!order || order.paymentStatus !== 'PAID') {
      notifiedPaidRef.current = null;
    }
  }, [order]);

  const activeOrder = liveOrder ?? order;
  const info = activeOrder?.paymentInfo;
  const isMethod4 = isClickCollectPayAtStoreOrder(activeOrder);

  const expiresAtMs = useMemo(() => {
    if (!activeOrder) return null;
    const iso = isMethod4
      ? activeOrder.pickupHoldExpiresAt
      : info?.expiresAt || activeOrder.paymentExpiresAt;
    if (!iso) return null;
    const parsed = Date.parse(iso);
    return Number.isNaN(parsed) ? null : parsed;
  }, [
    activeOrder,
    isMethod4,
    info?.expiresAt,
  ]);

  const remainingMs = expiresAtMs !== null ? expiresAtMs - nowMs : null;
  const isPaid = activeOrder?.paymentStatus === 'PAID';
  const isCancelledOrClosed = Boolean(
    activeOrder &&
      ['CANCELLED', 'COMPLETED', 'RETURNED_RMA'].includes(activeOrder.orderStatus)
  );
  const isExpired =
    !isPaid &&
    (isCancelledOrClosed ||
      activeOrder?.vietqrEligible === false ||
      (remainingMs !== null && remainingMs <= 0));

  const detailFetcher = fetchOrderDetail ?? orderService.getMyOrderDetail;

  // Đồng hồ đếm ngược / theo dõi hạn giữ mỗi giây
  useEffect(() => {
    if (!activeOrder || isPaid || isCancelledOrClosed) return;
    const timer = window.setInterval(() => {
      setNowMs(Date.now());
    }, 1000);
    return () => window.clearInterval(timer);
  }, [activeOrder, isPaid, isCancelledOrClosed]);

  // Tự động kiểm tra trạng thái đơn hàng mỗi 2.5 giây chờ Webhook SePay hoặc xác nhận tiền mặt tại quầy
  useEffect(() => {
    if (!activeOrder || isPaid || isCancelledOrClosed) return;

    let cancelled = false;
    const poll = async () => {
      try {
        const latest = await detailFetcher(activeOrder.id);
        if (cancelled) return;
        setLiveOrder(latest);
        if (
          latest.paymentStatus === 'PAID' &&
          notifiedPaidRef.current !== latest.id
        ) {
          notifiedPaidRef.current = latest.id;
          showToast(
            `${getPaymentStatusDisplayLabel(
              latest.paymentStatus,
              latest.actualPaymentMethod
            )} cho đơn ${latest.orderCode}!`,
            'success'
          );
          onOrderPaid?.(latest);
        }
      } catch {
        // Bỏ qua lỗi mạng tạm thời trong lúc polling
      }
    };

    const interval = window.setInterval(poll, 2500);
    return () => {
      cancelled = true;
      window.clearInterval(interval);
    };
  }, [activeOrder?.id, isPaid, isCancelledOrClosed, detailFetcher, onOrderPaid, showToast]);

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

  return (
    <Modal
      isOpen={Boolean(activeOrder)}
      onClose={onClose}
      title={
        isPaid
          ? getPaymentStatusDisplayLabel(
              activeOrder.paymentStatus,
              activeOrder.actualPaymentMethod
            )
          : 'Quét mã QR thanh toán đơn hàng'
      }
      subtitle={`Đơn hàng ${activeOrder.orderCode} • ${activeOrder.storeName}`}
      size="md"
      footer={
        <>
          <Button variant="outline" onClick={onClose}>
            Đóng
          </Button>
          {onGoToOrders && (
            <Button
              variant="primary"
              leftIcon={<CheckCircle2 className="w-4 h-4" />}
              onClick={onGoToOrders}
            >
              Xem đơn hàng của tôi
            </Button>
          )}
        </>
      }
    >
      <div className="space-y-4">
        {isPaid ? (
          <div className="rounded-2xl border border-success/35 bg-success-tint/70 p-5 text-center space-y-2.5">
            <div className="w-12 h-12 rounded-full bg-success text-white flex items-center justify-center mx-auto shadow-sm">
              <CheckCircle2 className="w-6 h-6" />
            </div>
            <div className="text-section font-bold text-success">
              {getPaymentStatusDisplayLabel(
                activeOrder.paymentStatus,
                activeOrder.actualPaymentMethod
              )}{' '}
              ({formatCurrencyVnd(activeOrder.totalAmount)})
            </div>
            <p className="m-0 text-caption text-fg">
              Hệ thống đã ghi nhận thanh toán cho đơn hàng{' '}
              <strong className="mono">{activeOrder.orderCode}</strong>. Không thể mở lại
              mã QR thu tiền cho đơn này.
            </p>
            {activeOrder.paidAt && (
              <div className="text-[11.5px] text-fg-muted mono">
                Thời gian xác nhận: {formatDateTimeVi(activeOrder.paidAt)}
              </div>
            )}
          </div>
        ) : isExpired ? (
          <div className="rounded-2xl border border-warning/40 bg-warning-tint/60 p-4 flex items-start gap-3 text-caption">
            <AlertTriangle className="w-5 h-5 text-warning shrink-0 mt-0.5" />
            <div className="space-y-1">
              <div className="font-bold text-fg">
                {isMethod4
                  ? 'Đơn hàng đã hủy hoặc hết thời hạn giữ hàng tại cửa hàng'
                  : 'Phiên giữ chỗ thanh toán QR đã hết hạn'}
              </div>
              <p className="m-0 text-fg-muted">
                {isMethod4
                  ? 'Đơn hàng không còn hiệu lực nên không thể mở mã QR để thu tiền mới.'
                  : 'Đơn hàng đã quá thời hạn 15 phút chờ chuyển khoản. Vui lòng không quét lại mã cũ và đặt đơn mới nếu bạn vẫn muốn mua sản phẩm.'}
              </p>
            </div>
          </div>
        ) : (
          <>
            <div className="rounded-2xl border border-accent-strong/30 bg-accent-tint/50 px-3.5 py-2.5 flex items-center justify-between gap-2 text-caption">
              <div className="flex items-center gap-2 text-fg font-semibold">
                <Loader2 className="w-4 h-4 text-accent-strong animate-spin shrink-0" />
                <span>
                  {isMethod4
                    ? 'Đang chờ chuyển khoản (tự động cập nhật) hoặc thanh toán tiền mặt tại quầy...'
                    : 'Đang chờ xác nhận tự động ngay khi tiền vào...'}
                </span>
              </div>
              {isMethod4 ? (
                activeOrder.pickupHoldExpiresAt && (
                  <div className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-container border border-line text-[11px] font-semibold text-fg shrink-0">
                    <Clock className="w-3.5 h-3.5 text-accent-strong" />
                    <span>Giữ đến {formatDateTimeVi(activeOrder.pickupHoldExpiresAt)}</span>
                  </div>
                )
              ) : (
                remainingMs !== null && (
                  <div className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-container border border-line mono font-bold text-danger shrink-0">
                    <Clock className="w-3.5 h-3.5" />
                    <span>{formatRemainingMmSs(remainingMs)}</span>
                  </div>
                )
              )}
            </div>

            {effectiveQrUrl && (
              <div className="rounded-2xl border border-line bg-white p-4 flex flex-col items-center justify-center">
                <img
                  src={effectiveQrUrl}
                  alt="Mã QR chuyển khoản"
                  className="w-60 h-60 object-contain"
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

        {activeOrder.orderChannel === 'CLICK_AND_COLLECT' && activeOrder.pickupCode && (
          <div className="rounded-2xl border border-accent-strong/30 bg-accent-tint/35 px-4 py-2.5 flex flex-wrap items-center justify-between gap-2 text-caption">
            <span className="inline-flex items-center gap-1.5 text-fg font-semibold">
              <KeyRound className="w-4 h-4 text-accent-strong" />
              <span>Mã nhận hàng tại quầy:</span>
              <strong className="mono text-accent-strong">{activeOrder.pickupCode}</strong>
            </span>
            <span className="text-[11px] text-fg-muted">
              Chỉ dùng đọc tại quầy, KHÔNG dùng làm nội dung chuyển khoản
            </span>
          </div>
        )}

        <div className="rounded-2xl border border-line bg-muted/40 p-4 space-y-2.5 text-caption">
          <div className="flex items-center justify-between gap-2">
            <span className="text-fg-muted">Ngân hàng thụ hưởng</span>
            <strong className="text-fg">{info.bankId}</strong>
          </div>
          <div className="flex items-center justify-between gap-2">
            <span className="text-fg-muted">Chủ tài khoản</span>
            <strong className="text-fg">{info.bankAccountName}</strong>
          </div>
          <div className="flex items-center justify-between gap-2">
            <span className="text-fg-muted">Số tài khoản nhận (VA)</span>
            <div className="inline-flex items-center gap-1.5">
              <strong className="mono text-fg">{info.bankAccountNo}</strong>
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
            <span className="text-fg-muted">Số tiền chính xác</span>
            <strong className="mono text-danger text-meta">
              {formatCurrencyVnd(activeOrder.totalAmount)}
            </strong>
          </div>
          <div className="flex items-center justify-between gap-2">
            <span className="text-fg-muted">Nội dung chuyển khoản (Mã đối chiếu)</span>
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

        {!isPaid && !isExpired && (
          <p className="m-0 text-[12px] text-fg-muted text-center">
            Mở ứng dụng Ngân hàng để quét mã VietQR. Vui lòng giữ nguyên{' '}
            <strong>đúng số tiền</strong> và <strong>nội dung chuyển khoản</strong> để hệ
            thống tự động xác nhận đơn hàng.
            {isMethod4
              ? ' Nếu chưa chuyển khoản, bạn vẫn có thể đóng cửa sổ này và thanh toán bằng tiền mặt khi đến nhận tại cửa hàng.'
              : ''}
          </p>
        )}
      </div>
    </Modal>
  );
};
