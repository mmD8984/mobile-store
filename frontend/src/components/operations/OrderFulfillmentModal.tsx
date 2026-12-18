import React, { useEffect, useState } from 'react';
import {
  AlertCircle,
  AlertTriangle,
  Banknote,
  Barcode,
  CheckCircle2,
  Clock,
  DollarSign,
  KeyRound,
  Plus,
  Printer,
  QrCode,
  RotateCcw,
  Sparkles,
  Store,
  Trash2,
  Truck,
} from 'lucide-react';
import { Order } from '@/types/models';
import { OrderStatus } from '@/types/enums';
import { enterpriseOpsService } from '@/services/enterpriseOpsService';
import { orderService } from '@/services/orderService';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/Input';
import { OrderStatusBadge, PaymentStatusBadge } from '@/components/ui/Badge';
import { VietQrModal } from '@/components/cart/VietQrModal';
import {
  canOpenVietQrForOrder,
  formatCurrencyVnd,
  formatDateTimeVi,
  getActualPaymentMethodLabel,
  getOrderChannelLabel,
  getOrderStatusLabel,
  getPaymentMethodLabel,
  isClickCollectPayAtStoreOrder,
  isOrderExpiredForQr,
} from '@/utils/formatters';
import { formatVariantBadges } from '@/utils/variantAttributes';

interface OrderFulfillmentModalProps {
  order: Order | null;
  isAdminMode?: boolean;
  serialInputs: Record<number, string>;
  onSerialInputChange: (orderItemId: number, val: string) => void;
  suggestedSerials: Record<number, string[]>;
  onLoadSuggestions: (skuId: number, storeId: number) => void;
  onAssignSerial: (orderItemId: number, imeiOverride?: string) => void;
  onRemoveSerial: (orderItemId: number, imei: string) => void;
  onTransitionStatus: (nextStatus: OrderStatus, note?: string) => void;
  onPushTo3pl?: (carrierCode: 'GHN' | 'GHTK') => void;
  onOpenReturnModal: () => void;
  onConfirmBankTransfer?: (gatewayTxId?: string) => void;
  onConfirmInStoreCashPayment?: (note?: string) => Promise<boolean>;
  onOrderUpdated?: (updated: Order) => void;
  onOpenRefundModal?: () => void;
  isBusy: boolean;
  error: string | null;
  onClose: () => void;
}

export const OrderFulfillmentModal: React.FC<OrderFulfillmentModalProps> = ({
  order,
  isAdminMode = false,
  serialInputs,
  onSerialInputChange,
  suggestedSerials,
  onLoadSuggestions,
  onAssignSerial,
  onRemoveSerial,
  onTransitionStatus,
  onPushTo3pl,
  onOpenReturnModal,
  onConfirmBankTransfer,
  onConfirmInStoreCashPayment,
  onOrderUpdated,
  onOpenRefundModal,
  isBusy,
  error,
  onClose,
}) => {
  const [gatewayTxId, setGatewayTxId] = useState('');
  const [qrModalOpen, setQrModalOpen] = useState(false);
  const [cashConfirmOpen, setCashConfirmOpen] = useState(false);
  const [cashNote, setCashNote] = useState('');

  useEffect(() => {
    if (!order) {
      setQrModalOpen(false);
      setCashConfirmOpen(false);
      setCashNote('');
    }
  }, [order]);

  // Tự động đồng bộ trạng thái thanh toán mỗi 2.5 giây khi đang mở xử lý đơn chờ QR
  useEffect(() => {
    if (!order || !canOpenVietQrForOrder(order)) return;

    let cancelled = false;
    const poll = async () => {
      try {
        const latest = await orderService.getManagedOrderDetail(order.id);
        if (cancelled) return;
        if (
          latest.paymentStatus !== order.paymentStatus ||
          latest.orderStatus !== order.orderStatus ||
          latest.actualPaymentMethod !== order.actualPaymentMethod
        ) {
          onOrderUpdated?.(latest);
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
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [
    order?.id,
    order?.paymentStatus,
    order?.orderStatus,
    order?.actualPaymentMethod,
    onOrderUpdated,
  ]);

  if (!order) return null;

  const isMethod4 = isClickCollectPayAtStoreOrder(order);
  const isQrEligible = canOpenVietQrForOrder(order);
  const isMethod4ExpiredOrCancelled =
    isMethod4 &&
    order.paymentStatus !== 'PAID' &&
    isOrderExpiredForQr(order);
  const actualMethodLabel = getActualPaymentMethodLabel(order.actualPaymentMethod);

  const canEditSerials = ['PENDING', 'CONFIRMED', 'PREPARING'].includes(
    order.orderStatus
  );

  const canConfirmBankTransfer =
    isAdminMode &&
    order.paymentMethod === 'VIETQR' &&
    order.paymentStatus !== 'PAID' &&
    order.orderStatus !== 'CANCELLED';

  const canProcessRefund =
    isAdminMode && order.paymentStatus === 'REFUND_PENDING';

  const requiresPaymentBeforeHandover =
    isMethod4 && order.paymentStatus !== 'PAID';

  const handleConfirmCashSubmit = async () => {
    if (!onConfirmInStoreCashPayment) return;
    const ok = await onConfirmInStoreCashPayment(cashNote);
    if (ok) {
      setCashConfirmOpen(false);
      setCashNote('');
    }
  };

  return (
    <>
    <Modal
      isOpen={Boolean(order)}
      onClose={() => {
        if (!qrModalOpen && !cashConfirmOpen) {
          onClose();
        }
      }}
      title={`Xử lý đơn hàng ${order.orderCode}`}
      subtitle={`${order.storeName} • ${getOrderChannelLabel(order.orderChannel)} • Đặt lúc ${formatDateTimeVi(order.createdAt)}`}
      size="xl"
      footer={
        <Button variant="outline" onClick={onClose}>
          Đóng
        </Button>
      }
    >
      <div className="space-y-5">
        {error && (
          <div className="p-3.5 rounded-2xl bg-danger-tint border border-danger/30 text-danger flex items-start gap-2">
            <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
            <span>{error}</span>
          </div>
        )}

        {/* Status & Customer Info */}
        <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
          <div className="p-3.5 rounded-2xl border border-line bg-muted/30 space-y-1">
            <div className="text-[11px] font-bold uppercase text-fg-subtle">
              Khách hàng
            </div>
            <div className="font-bold text-fg">{order.customerName}</div>
            <div className="mono text-fg-muted">{order.customerPhone}</div>
            {order.shippingAddress && (
              <div className="text-fg-muted text-[12px] pt-0.5">
                {order.shippingAddress}
              </div>
            )}
          </div>

          <div className="p-3.5 rounded-2xl border border-line bg-muted/30 space-y-1.5">
            <div className="text-[11px] font-bold uppercase text-fg-subtle">
              Trạng thái xử lý
            </div>
            <div className="flex flex-wrap gap-1.5">
              <OrderStatusBadge status={order.orderStatus} />
              <PaymentStatusBadge
                status={order.paymentStatus}
                actualPaymentMethod={order.actualPaymentMethod}
              />
            </div>
            <div className="text-[12px] text-fg-muted">
              {getPaymentMethodLabel(order.paymentMethod, order.orderChannel)}
            </div>
            {order.paymentStatus === 'PAID' && (actualMethodLabel || order.paymentConfirmedByName || order.paidAt) && (
              <div className="text-[11px] text-fg-muted space-y-0.5 pt-0.5 border-t border-line/60">
                {actualMethodLabel && (
                  <div>
                    Thực thu: <strong className="text-success">{actualMethodLabel}</strong>
                  </div>
                )}
                {order.paymentConfirmedByName && (
                  <div>
                    Người xác nhận: <strong className="text-fg">{order.paymentConfirmedByName}</strong>
                  </div>
                )}
                {order.paidAt && (
                  <div className="mono">Thu lúc: {formatDateTimeVi(order.paidAt)}</div>
                )}
              </div>
            )}
          </div>

          <div className="p-3.5 rounded-2xl border border-line bg-muted/30 space-y-1">
            <div className="text-[11px] font-bold uppercase text-fg-subtle">
              Giá trị đơn hàng
            </div>
            <div className="mono text-section font-extrabold text-danger">
              {formatCurrencyVnd(order.totalAmount)}
            </div>
            <div className="text-[12px] text-fg-muted">
              Tạm tính {formatCurrencyVnd(order.subtotalAmount)} • Ship{' '}
              {formatCurrencyVnd(order.shippingFee)}
            </div>
          </div>
        </div>

        {/* Method 4: Thu tiền tại quầy (Tiền mặt hoặc Quét QR tự động SePay) */}
        {isMethod4 && isQrEligible && (
          <div className="p-4 rounded-2xl border border-accent-strong/30 bg-accent-tint/40 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
            <div className="space-y-0.5">
              <div className="font-bold text-fg flex items-center gap-1.5">
                <DollarSign className="w-4 h-4 text-accent-strong" />
                <span>Thu tiền đơn Nhận tại cửa hàng</span>
              </div>
              <div className="text-[12px] text-fg-muted">
                Khách có thể quét mã QR chuyển khoản (tự động cập nhật) hoặc thanh toán{' '}
                <strong className="mono text-danger">
                  {formatCurrencyVnd(order.totalAmount)}
                </strong>{' '}
                bằng tiền mặt tại quầy.
              </div>
            </div>
            <div className="flex flex-wrap items-center gap-2 shrink-0">
              <Button
                variant="outline"
                size="sm"
                leftIcon={<QrCode className="w-4 h-4 text-accent-strong" />}
                onClick={() => setQrModalOpen(true)}
              >
                Mã QR thanh toán
              </Button>
              {onConfirmInStoreCashPayment && (
                <Button
                  variant="primary"
                  size="sm"
                  isLoading={isBusy}
                  leftIcon={<Banknote className="w-4 h-4" />}
                  onClick={() => {
                    setCashNote('');
                    setCashConfirmOpen(true);
                  }}
                >
                  Xác nhận đã thanh toán
                </Button>
              )}
            </div>
          </div>
        )}

        {isMethod4ExpiredOrCancelled && (
          <div className="p-3.5 rounded-2xl border border-warning/40 bg-warning-tint/60 flex items-start gap-2.5 text-caption">
            <AlertTriangle className="w-4 h-4 text-warning shrink-0 mt-0.5" />
            <div className="text-fg-muted">
              Đơn hàng đã hủy hoặc quá thời hạn giữ hàng nên ngừng mở mã QR và ngừng thu
              tiền mới.
            </div>
          </div>
        )}

        {/* Admin Financial Actions */}
        {(canConfirmBankTransfer || canProcessRefund) && (
          <div className="p-4 rounded-2xl border border-accent-strong/30 bg-accent-tint/40 space-y-3">
            <div className="font-bold text-fg flex items-center gap-1.5">
              <DollarSign className="w-4 h-4 text-accent-strong" />
              <span>Đối soát tài chính đơn hàng</span>
            </div>

            {canConfirmBankTransfer && onConfirmBankTransfer && (
              <div className="flex flex-col sm:flex-row items-stretch sm:items-end gap-2.5">
                <Input
                  label="Mã giao dịch ngân hàng (tùy chọn)"
                  value={gatewayTxId}
                  onChange={(e) => setGatewayTxId(e.target.value)}
                  placeholder="Nhập mã giao dịch sao kê..."
                  wrapperClassName="flex-1"
                />
                <Button
                  variant="primary"
                  isLoading={isBusy}
                  onClick={() => onConfirmBankTransfer(gatewayTxId)}
                  leftIcon={<CheckCircle2 className="w-4 h-4" />}
                >
                  Xác nhận đã nhận tiền chuyển khoản
                </Button>
              </div>
            )}

            {canProcessRefund && onOpenRefundModal && (
              <div className="flex items-center justify-between gap-3 flex-wrap">
                <span className="text-fg-muted">
                  Đơn hàng đã hủy và đang chờ hoàn trả tiền chuyển khoản cho khách.
                </span>
                <Button
                  variant="primary"
                  onClick={onOpenRefundModal}
                  leftIcon={<RotateCcw className="w-4 h-4" />}
                >
                  Thực hiện hoàn tiền
                </Button>
              </div>
            )}
          </div>
        )}

        {/* Order Items & IMEI Scanning */}
        <div className="rounded-2xl border border-line overflow-hidden">
          <div className="px-4 py-3 bg-muted/60 border-b border-line font-bold text-fg flex items-center justify-between">
            <span>Sản phẩm & gán mã IMEI xuất kho</span>
            <span className="text-[11.5px] font-medium text-fg-muted">
              {order.items.length} dòng sản phẩm
            </span>
          </div>

          <div className="divide-y divide-line">
            {order.items.map((item) => {
              const assigned = item.assignedImeis || [];
              const suggestions = suggestedSerials[item.skuId] || [];
              const variantBadges = formatVariantBadges(
                item.variantAttributesSnapshot
              );

              return (
                <div key={item.id} className="p-4 space-y-3">
                  <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                    <div className="flex items-start gap-3 min-w-0">
                      {item.thumbnailUrl && (
                        <img
                          src={item.thumbnailUrl}
                          alt={item.productNameSnapshot}
                          className="w-12 h-12 rounded-xl border border-line bg-muted/40 p-1 object-contain shrink-0"
                        />
                      )}
                      <div className="space-y-1 min-w-0">
                        <div className="font-bold text-meta text-fg">
                          {item.productNameSnapshot} — {item.skuNameSnapshot}
                        </div>
                        {variantBadges.length > 0 && (
                          <div className="flex flex-wrap items-center gap-1.5">
                            {variantBadges.map((b) => (
                              <span
                                key={b.canonicalKey}
                                className="px-2 py-0.5 rounded-md bg-muted border border-line text-[11px] text-fg"
                              >
                                <span className="text-fg-muted">{b.label}:</span>{' '}
                                <strong>{b.value}</strong>
                              </span>
                            ))}
                            {item.skuCode && (
                              <span className="mono text-[11px] text-fg-subtle">
                                ({item.skuCode})
                              </span>
                            )}
                          </div>
                        )}
                        <div className="text-fg-muted text-caption">
                          Số lượng cần xuất:{' '}
                          <strong className="mono text-fg">{item.quantity}</strong> • Đơn
                          giá:{' '}
                          <span className="mono">
                            {formatCurrencyVnd(item.unitPrice)}
                          </span>
                        </div>
                      </div>
                    </div>
                    <div className="mono font-bold text-fg shrink-0">
                      {formatCurrencyVnd(item.totalAmount)}
                    </div>
                  </div>

                  {item.requiresSerial && (
                    <div className="p-3.5 rounded-2xl bg-muted/35 border border-line space-y-2.5">
                      <div className="flex items-center justify-between gap-2 flex-wrap">
                        <span className="inline-flex items-center gap-1.5 font-semibold text-fg">
                          <Barcode className="w-4 h-4 text-accent-strong" />
                          <span>
                            Đã quét {assigned.length}/{item.quantity} mã IMEI
                          </span>
                        </span>

                        {canEditSerials && assigned.length < item.quantity && (
                          <button
                            type="button"
                            onClick={() =>
                              onLoadSuggestions(item.skuId, order.storeId)
                            }
                            className="inline-flex items-center gap-1 text-[11.5px] font-semibold text-accent-strong hover:underline cursor-pointer"
                          >
                            <Sparkles className="w-3.5 h-3.5" />
                            <span>Xem IMEI đang có trong kho</span>
                          </button>
                        )}
                      </div>

                      {assigned.length > 0 && (
                        <div className="flex flex-wrap gap-1.5">
                          {assigned.map((imei) => (
                            <span
                              key={imei}
                              className="inline-flex items-center gap-1.5 mono text-[11.5px] px-2.5 py-1 rounded-lg bg-container border border-line font-semibold text-fg"
                            >
                              <span>{imei}</span>
                              {canEditSerials && (
                                <button
                                  type="button"
                                  onClick={() => onRemoveSerial(item.id, imei)}
                                  disabled={isBusy}
                                  className="text-fg-subtle hover:text-danger cursor-pointer"
                                  title="Gỡ mã IMEI này"
                                >
                                  <Trash2 className="w-3 h-3" />
                                </button>
                              )}
                            </span>
                          ))}
                        </div>
                      )}

                      {canEditSerials && assigned.length < item.quantity && (
                        <div className="space-y-2">
                          <div className="flex items-center gap-2">
                            <input
                              type="text"
                              inputMode="numeric"
                              maxLength={15}
                              value={serialInputs[item.id] || ''}
                              onChange={(e) =>
                                onSerialInputChange(
                                  item.id,
                                  e.target.value.replace(/\D/g, '')
                                )
                              }
                              onKeyDown={(e) => {
                                if (e.key === 'Enter') {
                                  e.preventDefault();
                                  onAssignSerial(item.id);
                                }
                              }}
                              placeholder="Quét hoặc nhập mã IMEI 15 chữ số..."
                              className="flex-1 h-9 px-3 rounded-xl border border-line bg-container mono text-caption text-fg outline-none focus:border-fg"
                            />
                            <Button
                              variant="primary"
                              size="sm"
                              isLoading={isBusy}
                              onClick={() => onAssignSerial(item.id)}
                              leftIcon={<Plus className="w-3.5 h-3.5" />}
                            >
                              Gán IMEI
                            </Button>
                          </div>

                          {suggestions.length > 0 && (
                            <div className="flex flex-wrap items-center gap-1.5 pt-0.5">
                              <span className="text-[11px] text-fg-subtle">
                                Chọn nhanh trong kho:
                              </span>
                              {suggestions
                                .filter((s) => !assigned.includes(s))
                                .map((s) => (
                                  <button
                                    key={s}
                                    type="button"
                                    onClick={() => onAssignSerial(item.id, s)}
                                    className="mono text-[11px] px-2 py-0.5 rounded-md bg-accent-tint hover:bg-accent text-accent-strong hover:text-on-accent font-semibold transition-colors cursor-pointer"
                                  >
                                    + {s}
                                  </button>
                                ))}
                            </div>
                          )}
                        </div>
                      )}
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        </div>

        {/* Click & Collect Pickup Info & 3PL Shipment Label (CN 25, CN 41) */}
        {order.orderChannel === 'CLICK_AND_COLLECT' && order.pickupCode && (
          <div className="p-3.5 rounded-2xl bg-accent-tint/60 border border-accent-strong/30 flex flex-wrap items-center justify-between gap-2 text-caption">
            <span className="inline-flex items-center gap-1.5 font-bold text-fg">
              <KeyRound className="w-4 h-4 text-accent-strong" />
              <span>
                Mã đối chiếu nhận tại quầy:{' '}
                <strong className="mono text-accent-strong">{order.pickupCode}</strong>
              </span>
            </span>
            {order.pickupHoldExpiresAt && (
              <span className="text-fg-muted">
                Hạn giữ 24h: {formatDateTimeVi(order.pickupHoldExpiresAt)}
              </span>
            )}
          </div>
        )}

        {order.shipment && (
          <div className="p-3.5 rounded-2xl border border-line bg-muted/30 flex flex-wrap items-center justify-between gap-3 text-caption">
            <div>
              <div className="font-bold text-fg flex items-center gap-1.5">
                <Truck className="w-4 h-4 text-accent-strong" />
                <span>
                  Vận đơn {order.shipment.carrierCode}:{' '}
                  <strong className="mono text-accent-strong">
                    {order.shipment.trackingCode}
                  </strong>
                </span>
              </div>
              <div className="text-fg-muted text-[11.5px] mt-0.5">
                Trạng thái hãng vận chuyển: <strong>{order.shipment.shipmentStatus}</strong>
              </div>
            </div>
            <a
              href={enterpriseOpsService.getShipmentLabelUrl(order.shipment.id)}
              target="_blank"
              rel="noreferrer"
              className="inline-flex items-center gap-1.5 h-9 px-3 rounded-xl bg-primary text-on-primary text-caption font-semibold no-underline shadow-sm"
            >
              <Printer className="w-3.5 h-3.5" />
              <span>In nhãn vận đơn A6</span>
            </a>
          </div>
        )}

        {/* Status Transition Buttons */}
        {!order.isSplitParent &&
          order.orderStatus !== 'COMPLETED' &&
          order.orderStatus !== 'CANCELLED' && (
            <div className="p-4 rounded-2xl border border-line bg-muted/30 flex flex-wrap items-center justify-between gap-3">
              <span className="font-bold text-fg">Cập nhật bước tiếp theo:</span>
              <div className="flex flex-wrap items-center gap-2">
                {order.orderStatus === 'PENDING' && (
                  <>
                    <Button
                      variant="primary"
                      size="sm"
                      isLoading={isBusy}
                      onClick={() =>
                        onTransitionStatus(
                          'PREPARING',
                          'Cửa hàng xác nhận đơn và bắt đầu đóng gói sản phẩm'
                        )
                      }
                    >
                      Xác nhận &amp; Đóng gói
                    </Button>
                    <Button
                      variant="danger"
                      size="sm"
                      isLoading={isBusy}
                      onClick={() =>
                        onTransitionStatus(
                          'CANCELLED',
                          'Cửa hàng hủy đơn theo yêu cầu xác nhận'
                        )
                      }
                    >
                      Hủy đơn
                    </Button>
                  </>
                )}

                {(order.orderStatus === 'CONFIRMED' ||
                  order.orderStatus === 'PREPARING') &&
                  order.orderChannel === 'CLICK_AND_COLLECT' && (
                    <>
                      <Button
                        variant="primary"
                        size="sm"
                        isLoading={isBusy}
                        leftIcon={<Store className="w-4 h-4" />}
                        onClick={() =>
                          onTransitionStatus(
                            'READY_FOR_PICKUP',
                            'Đã quét đủ IMEI và chuẩn bị sẵn máy tại quầy đón khách'
                          )
                        }
                      >
                        Báo sẵn sàng nhận tại quầy
                      </Button>
                      <Button
                        variant="danger"
                        size="sm"
                        isLoading={isBusy}
                        onClick={() =>
                          onTransitionStatus('CANCELLED', 'Hủy đơn giữ tại cửa hàng')
                        }
                      >
                        Hủy đơn
                      </Button>
                    </>
                  )}

                {order.orderStatus === 'READY_FOR_PICKUP' && (
                  <>
                    <div className="flex flex-wrap items-center gap-2">
                      <Button
                        variant="primary"
                        size="sm"
                        isLoading={isBusy}
                        disabled={isBusy || requiresPaymentBeforeHandover}
                        leftIcon={<CheckCircle2 className="w-4 h-4" />}
                        onClick={() =>
                          onTransitionStatus(
                            'COMPLETED',
                            'Đã đối chiếu mã nhận hàng, bàn giao máy tại quầy và kích hoạt bảo hành'
                          )
                        }
                      >
                        Xác nhận khách đã nhận máy
                      </Button>
                      <Button
                        variant="danger"
                        size="sm"
                        isLoading={isBusy}
                        onClick={() =>
                          onTransitionStatus(
                            'CANCELLED',
                            'Khách không đến nhận hàng tại quầy'
                          )
                        }
                      >
                        Hủy đơn &amp; nhả kho
                      </Button>
                    </div>
                    {requiresPaymentBeforeHandover && (
                      <div className="w-full text-[11.5px] text-warning font-semibold">
                        Vui lòng thu tiền mặt bằng nút &ldquo;Xác nhận đã thanh toán&rdquo;
                        hoặc để khách quét mã QR thanh toán trước khi bàn giao máy.
                      </div>
                    )}
                  </>
                )}

                {(order.orderStatus === 'CONFIRMED' ||
                  order.orderStatus === 'PREPARING') &&
                  order.orderChannel !== 'CLICK_AND_COLLECT' && (
                    <>
                      {onPushTo3pl && !order.shipment && (
                        <>
                          <Button
                            variant="primary"
                            size="sm"
                            isLoading={isBusy}
                            leftIcon={<Truck className="w-4 h-4" />}
                            onClick={() => onPushTo3pl('GHN')}
                          >
                            Đẩy đơn GHN &amp; Giao hàng
                          </Button>
                          <Button
                            variant="secondary"
                            size="sm"
                            isLoading={isBusy}
                            leftIcon={<Truck className="w-4 h-4" />}
                            onClick={() => onPushTo3pl('GHTK')}
                          >
                            Đẩy đơn GHTK
                          </Button>
                        </>
                      )}
                      <Button
                        variant="outline"
                        size="sm"
                        isLoading={isBusy}
                        onClick={() =>
                          onTransitionStatus(
                            'SHIPPING',
                            'Đã đóng gói đủ IMEI và bàn giao vận chuyển'
                          )
                        }
                      >
                        Tự giao nội bộ
                      </Button>
                      <Button
                        variant="danger"
                        size="sm"
                        isLoading={isBusy}
                        onClick={() =>
                          onTransitionStatus('CANCELLED', 'Hủy đơn trước khi xuất giao')
                        }
                      >
                        Hủy đơn
                      </Button>
                    </>
                  )}

                {order.orderStatus === 'SHIPPING' && (
                  <>
                    <Button
                      variant="primary"
                      size="sm"
                      isLoading={isBusy}
                      leftIcon={<CheckCircle2 className="w-4 h-4" />}
                      onClick={() =>
                        onTransitionStatus(
                          'COMPLETED',
                          'Khách hàng đã nhận máy thành công và kích hoạt bảo hành'
                        )
                      }
                    >
                      Hoàn tất giao hàng
                    </Button>
                    <Button
                      variant="outline"
                      size="sm"
                      isLoading={isBusy}
                      onClick={() =>
                        onTransitionStatus(
                          'DELIVERY_FAILED',
                          'Giao hàng chưa thành công, chờ nhận lại máy về kho'
                        )
                      }
                    >
                      Giao chưa thành công
                    </Button>
                  </>
                )}

                {order.orderStatus === 'DELIVERY_FAILED' && (
                  <Button
                    variant="primary"
                    size="sm"
                    isLoading={isBusy}
                    leftIcon={<RotateCcw className="w-4 h-4" />}
                    onClick={onOpenReturnModal}
                  >
                    Nhận lại hàng về kho
                  </Button>
                )}
              </div>
            </div>
          )}

        {/* Order History */}
        {order.histories && order.histories.length > 0 && (
          <div className="space-y-2">
            <div className="font-bold text-fg flex items-center gap-1.5">
              <Clock className="w-4 h-4 text-accent-strong" />
              <span>Lịch sử xử lý</span>
            </div>
            <div className="space-y-1.5 max-h-44 overflow-y-auto border-l-2 border-line pl-3.5 ml-1.5">
              {order.histories.map((h) => (
                <div key={h.id} className="text-[12px]">
                  <span className="font-bold text-fg">
                    {getOrderStatusLabel(h.toStatus)}
                  </span>{' '}
                  <span className="mono text-fg-subtle">
                    ({formatDateTimeVi(h.createdAt)})
                  </span>
                  {h.note && <div className="text-fg-muted">{h.note}</div>}
                </div>
              ))}
            </div>
          </div>
        )}
      </div>
    </Modal>

    <VietQrModal
      order={qrModalOpen ? order : null}
      fetchOrderDetail={orderService.getManagedOrderDetail}
      onClose={() => setQrModalOpen(false)}
      onOrderPaid={(paidOrder) => {
        onOrderUpdated?.(paidOrder);
      }}
    />

    <Modal
      isOpen={cashConfirmOpen}
      onClose={() => {
        if (!isBusy) setCashConfirmOpen(false);
      }}
      title="Xác nhận thu tiền mặt"
      subtitle={`Đơn hàng ${order.orderCode} • ${order.customerName}`}
      size="sm"
      footer={
        <>
          <Button
            variant="outline"
            disabled={isBusy}
            onClick={() => setCashConfirmOpen(false)}
          >
            Hủy
          </Button>
          <Button
            variant="primary"
            isLoading={isBusy}
            leftIcon={<Banknote className="w-4 h-4" />}
            onClick={handleConfirmCashSubmit}
          >
            Xác nhận đã thu tiền mặt
          </Button>
        </>
      }
    >
      <div className="space-y-3 text-caption">
        <div className="p-3.5 rounded-2xl border border-accent-strong/30 bg-accent-tint/50 font-semibold text-fg">
          Bạn đã nhận đủ{' '}
          <strong className="mono text-danger">
            {formatCurrencyVnd(order.totalAmount)}
          </strong>{' '}
          tiền mặt cho đơn <strong className="mono">{order.orderCode}</strong> chưa?
        </div>

        <Input
          label="Ghi chú thu tiền mặt (tùy chọn)"
          value={cashNote}
          onChange={(e) => setCashNote(e.target.value)}
          placeholder="VD: Thu đủ tiền mặt tại quầy..."
        />

        <p className="m-0 text-[11.5px] text-fg-muted">
          Thao tác này chỉ dùng để ghi nhận thu <strong>Tiền mặt</strong> tại quầy.
          Chuyển khoản ngân hàng qua mã QR được hệ thống tự động xác nhận qua SePay.
        </p>
      </div>
    </Modal>
    </>
  );
};
