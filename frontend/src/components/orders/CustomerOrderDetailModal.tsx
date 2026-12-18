import React from 'react';
import { Link } from 'react-router-dom';
import {
  Clock,
  Download,
  FileText,
  ImageOff,
  KeyRound,
  MapPin,
  QrCode,
  ShieldCheck,
  Split,
  Truck,
} from 'lucide-react';
import { Order } from '@/types/models';
import { promotionAndLoyaltyService } from '@/services/promotionAndLoyaltyService';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { OrderStatusBadge, PaymentStatusBadge } from '@/components/ui/Badge';
import {
  canOpenVietQrForOrder,
  formatCurrencyVnd,
  formatDateTimeVi,
  getActualPaymentMethodLabel,
  getOrderChannelLabel,
  getOrderStatusLabel,
  getPaymentMethodLabel,
} from '@/utils/formatters';
import { formatVariantBadges } from '@/utils/variantAttributes';

interface CustomerOrderDetailModalProps {
  order: Order | null;
  onClose: () => void;
  onOpenQr?: (order: Order) => void;
}

export const CustomerOrderDetailModal: React.FC<
  CustomerOrderDetailModalProps
> = ({ order, onClose, onOpenQr }) => {
  if (!order) return null;

  const showVietQrBtn = Boolean(onOpenQr && canOpenVietQrForOrder(order));
  const actualMethodLabel = getActualPaymentMethodLabel(order.actualPaymentMethod);

  return (
    <Modal
      isOpen={Boolean(order)}
      onClose={onClose}
      title={`Chi tiết đơn hàng ${order.orderCode}`}
      subtitle={`Đặt lúc ${formatDateTimeVi(order.createdAt)} • ${getOrderChannelLabel(order.orderChannel)}`}
      size="lg"
      footer={
        <Button variant="primary" onClick={onClose}>
          Đóng
        </Button>
      }
    >
      <div className="space-y-5 text-caption">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex flex-wrap items-center gap-2">
            <OrderStatusBadge status={order.orderStatus} />
            <PaymentStatusBadge
              status={order.paymentStatus}
              actualPaymentMethod={order.actualPaymentMethod}
            />
          </div>
          {showVietQrBtn && (
            <button
              type="button"
              onClick={() => onOpenQr?.(order)}
              className="inline-flex items-center gap-1.5 h-9 px-3 rounded-xl bg-accent-tint border border-accent-strong/30 text-accent-strong text-caption font-semibold cursor-pointer"
            >
              <QrCode className="w-3.5 h-3.5" />
              <span>Mã QR thanh toán</span>
            </button>
          )}
        </div>

        {/* Click & Collect Pickup Banner */}
        {order.orderChannel === 'CLICK_AND_COLLECT' && order.pickupCode && (
          <div className="p-3.5 rounded-2xl bg-accent-tint/60 border border-accent-strong/30 flex flex-wrap items-center justify-between gap-2">
            <div className="space-y-0.5">
              <div className="flex items-center gap-2">
                <KeyRound className="w-4 h-4 text-accent-strong" />
                <span className="text-fg">
                  Mã nhận hàng tại quầy:{' '}
                  <strong className="mono text-meta text-accent-strong">
                    {order.pickupCode}
                  </strong>
                </span>
              </div>
              <div className="text-[11px] text-fg-muted">
                Mã đối chiếu chuyển khoản thanh toán:{' '}
                <strong className="mono text-fg">{order.orderCode}</strong>
              </div>
            </div>
            {order.pickupHoldExpiresAt && (
              <span className="text-[11.5px] text-fg-muted">
                Thời hạn giữ máy: {formatDateTimeVi(order.pickupHoldExpiresAt)}
              </span>
            )}
          </div>
        )}

        {/* Shipping & Store Info */}
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <div className="p-3.5 rounded-2xl border border-line bg-muted/30 space-y-1">
            <div className="text-[11px] font-bold uppercase text-fg-subtle">
              Thông tin người nhận
            </div>
            <div className="font-bold text-fg">
              {order.customerName} • <span className="mono">{order.customerPhone}</span>
            </div>
            {order.shippingAddress && (
              <div className="text-fg-muted">{order.shippingAddress}</div>
            )}
          </div>

          <div className="p-3.5 rounded-2xl border border-line bg-muted/30 space-y-1">
            <div className="text-[11px] font-bold uppercase text-fg-subtle flex items-center gap-1">
              <MapPin className="w-3 h-3 text-accent-strong" />
              <span>
                {order.isSplitParent ? 'Điều phối đa kho' : 'Cửa hàng phục vụ'}
              </span>
            </div>
            <div className="font-bold text-fg">
              {order.isSplitParent
                ? `Tự động tách ${order.subOrders?.length || 0} kiện hàng`
                : order.storeName}
            </div>
            {!order.isSplitParent && (
              <div className="text-fg-muted">{order.storeAddress}</div>
            )}
          </div>
        </div>

        {/* Sub-orders when Split Order (CN 24) */}
        {order.subOrders && order.subOrders.length > 0 && (
          <div className="rounded-2xl border border-warning/35 bg-warning-tint/30 p-4 space-y-3">
            <div className="font-bold text-fg flex items-center gap-1.5">
              <Split className="w-4 h-4 text-warning" />
              <span>Chi tiết các kiện hàng tách kho ({order.subOrders.length} kiện)</span>
            </div>
            <div className="space-y-2.5">
              {order.subOrders.map((sub, idx) => (
                <div
                  key={sub.id}
                  className="p-3 rounded-xl bg-container border border-line space-y-1.5"
                >
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <span className="font-bold text-fg">
                      Kiện {idx + 1}: <span className="mono">{sub.orderCode}</span> —{' '}
                      {sub.storeName}
                    </span>
                    <OrderStatusBadge status={sub.orderStatus} />
                  </div>
                  <div className="text-fg-muted text-[11.5px]">
                    {sub.items
                      .map((it) => `${it.productNameSnapshot} (x${it.quantity})`)
                      .join(' • ')}
                  </div>
                  <div className="flex items-center justify-between text-[11.5px] pt-1 border-t border-line/60">
                    <span className="text-fg-muted">
                      {sub.shipment?.trackingCode
                        ? `Vận đơn ${sub.shipment.carrierCode}: ${sub.shipment.trackingCode}`
                        : 'Đang chuẩn bị xuất kho'}
                    </span>
                    <strong className="mono text-fg">
                      {formatCurrencyVnd(sub.totalAmount)}
                    </strong>
                  </div>
                </div>
              ))}
            </div>
          </div>
        )}

        {/* 3PL Shipment Tracking (CN 41) */}
        {order.shipment && (
          <div className="rounded-2xl border border-line bg-muted/25 p-4 space-y-2.5">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="font-bold text-fg flex items-center gap-1.5">
                <Truck className="w-4 h-4 text-accent-strong" />
                <span>
                  Vận chuyển {order.shipment.carrierCode} • Mã vận đơn:{' '}
                  <span className="mono text-accent-strong">
                    {order.shipment.trackingCode}
                  </span>
                </span>
              </div>
              <span className="px-2 py-0.5 rounded-md bg-container border border-line font-semibold text-[11px]">
                {order.shipment.shipmentStatus}
              </span>
            </div>
            {order.shipment.trackingLogs && order.shipment.trackingLogs.length > 0 && (
              <div className="space-y-1.5 pt-2 border-t border-line/60">
                {order.shipment.trackingLogs.map((log) => (
                  <div
                    key={log.id}
                    className="flex items-center justify-between gap-2 text-[11.5px]"
                  >
                    <span className="text-fg">
                      <strong>{log.carrierStatus}</strong>
                      {log.locationDescription ? ` — ${log.locationDescription}` : ''}
                    </span>
                    <span className="mono text-fg-subtle shrink-0">
                      {formatDateTimeVi(log.eventTime)}
                    </span>
                  </div>
                ))}
              </div>
            )}
          </div>
        )}

        {/* VAT E-Invoice (CN 42) */}
        {order.vatInvoice && (
          <div className="rounded-2xl border border-accent-strong/30 bg-accent-tint/25 p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
            <div className="space-y-0.5">
              <div className="font-bold text-fg flex items-center gap-1.5">
                <FileText className="w-4 h-4 text-accent-strong" />
                <span>
                  Hóa đơn điện tử GTGT ({order.vatInvoice.status})
                </span>
              </div>
              <div className="text-[11.5px] text-fg-muted">
                MST: <strong className="mono">{order.vatInvoice.buyerTaxCode}</strong> —{' '}
                {order.vatInvoice.buyerCompanyName}
              </div>
              {order.vatInvoice.invoiceNumber && (
                <div className="text-[11.5px] text-fg-muted">
                  Số HĐ:{' '}
                  <strong className="mono text-fg">
                    {order.vatInvoice.invoiceSeries}-{order.vatInvoice.invoiceNumber}
                  </strong>
                </div>
              )}
            </div>
            {order.vatInvoice.status === 'ISSUED' && (
              <div className="flex items-center gap-2 shrink-0">
                <a
                  href={promotionAndLoyaltyService.getInvoicePdfUrl(order.vatInvoice.id)}
                  target="_blank"
                  rel="noreferrer"
                  className="inline-flex items-center gap-1 h-8 px-3 rounded-xl bg-primary text-on-primary text-[11.5px] font-semibold no-underline"
                >
                  <Download className="w-3.5 h-3.5" />
                  <span>Bản thể hiện PDF</span>
                </a>
                <a
                  href={promotionAndLoyaltyService.getInvoiceXmlUrl(order.vatInvoice.id)}
                  target="_blank"
                  rel="noreferrer"
                  className="inline-flex items-center gap-1 h-8 px-3 rounded-xl border border-line bg-container text-fg text-[11.5px] font-semibold no-underline"
                >
                  <span>Tải XML</span>
                </a>
              </div>
            )}
          </div>
        )}

        {/* Items */}
        <div className="rounded-2xl border border-line overflow-hidden">
          <div className="px-4 py-2.5 bg-muted/60 border-b border-line font-bold text-fg">
            Sản phẩm trong đơn ({order.items.length})
          </div>
          <div className="divide-y divide-line">
            {order.items.map((item) => {
              const variantBadges = formatVariantBadges(
                item.variantAttributesSnapshot
              );
              return (
                <div
                  key={item.id}
                  className="p-3.5 flex flex-col sm:flex-row sm:items-center justify-between gap-3"
                >
                  <div className="flex items-start gap-3 min-w-0">
                    {item.thumbnailUrl ? (
                      <img
                        src={item.thumbnailUrl}
                        alt={item.productNameSnapshot}
                        className="w-14 h-14 rounded-xl border border-line bg-muted/40 p-1.5 object-contain shrink-0"
                      />
                    ) : (
                      <div className="w-14 h-14 rounded-xl border border-line bg-muted/40 flex items-center justify-center text-fg-subtle shrink-0">
                        <ImageOff className="w-4 h-4" />
                      </div>
                    )}
                    <div className="space-y-1 min-w-0">
                      <div className="font-semibold text-fg">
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
                        </div>
                      )}
                      <div className="text-fg-muted">
                        {formatCurrencyVnd(item.unitPrice)} x{' '}
                        <strong className="mono text-fg">{item.quantity}</strong>
                      </div>
                      {item.assignedImeis && item.assignedImeis.length > 0 && (
                        <div className="flex flex-wrap items-center gap-1.5 pt-0.5">
                          <ShieldCheck className="w-3.5 h-3.5 text-accent-strong" />
                          {item.assignedImeis.map((imei) => (
                            <Link
                              key={imei}
                              to={`/warranty?imei=${imei}`}
                              onClick={onClose}
                              className="mono text-[11px] px-2 py-0.5 rounded bg-accent-tint text-accent-strong font-semibold no-underline hover:underline"
                            >
                              IMEI: {imei}
                            </Link>
                          ))}
                        </div>
                      )}
                    </div>
                  </div>
                  <div className="mono font-bold text-fg shrink-0">
                    {formatCurrencyVnd(item.totalAmount)}
                  </div>
                </div>
              );
            })}
          </div>
        </div>

        {/* Payment Summary */}
        <div className="p-4 rounded-2xl border border-line bg-muted/30 space-y-1.5">
          <div className="flex justify-between text-fg-muted">
            <span>Phương thức thanh toán</span>
            <strong className="text-fg">
              {getPaymentMethodLabel(order.paymentMethod, order.orderChannel)}
            </strong>
          </div>
          {order.paymentStatus === 'PAID' && actualMethodLabel && (
            <div className="flex justify-between text-fg-muted">
              <span>Hình thức thực thu</span>
              <strong className="text-success">{actualMethodLabel}</strong>
            </div>
          )}
          {order.paidAt && (
            <div className="flex justify-between text-fg-muted">
              <span>Thời điểm thanh toán</span>
              <span className="mono text-fg">{formatDateTimeVi(order.paidAt)}</span>
            </div>
          )}
          <div className="flex justify-between text-fg-muted">
            <span>Tạm tính</span>
            <span className="mono text-fg">{formatCurrencyVnd(order.subtotalAmount)}</span>
          </div>
          {(order.voucherDiscountAmount ?? 0) > 0 && (
            <div className="flex justify-between text-success">
              <span>Giảm giá mã ưu đãi</span>
              <span className="mono font-semibold">
                -{formatCurrencyVnd(order.voucherDiscountAmount || 0)}
              </span>
            </div>
          )}
          {(order.loyaltyDiscountAmount ?? 0) > 0 && (
            <div className="flex justify-between text-success">
              <span>Đổi {order.loyaltyPointsRedeemed || 0} điểm thành viên</span>
              <span className="mono font-semibold">
                -{formatCurrencyVnd(order.loyaltyDiscountAmount || 0)}
              </span>
            </div>
          )}
          <div className="flex justify-between text-fg-muted">
            <span>Phí vận chuyển</span>
            <span className="mono text-fg">
              {order.shippingFee === 0
                ? 'Miễn phí'
                : formatCurrencyVnd(order.shippingFee)}
            </span>
          </div>
          {order.refundedAmount > 0 && (
            <div className="flex justify-between text-info">
              <span>Đã hoàn tiền</span>
              <span className="mono font-bold">
                {formatCurrencyVnd(order.refundedAmount)}
              </span>
            </div>
          )}
          {(order.loyaltyPointsEarned ?? 0) > 0 && (
            <div className="flex justify-between text-accent-strong">
              <span>Điểm thưởng tích lũy từ đơn này</span>
              <span className="mono font-bold">+{order.loyaltyPointsEarned} điểm</span>
            </div>
          )}
          <div className="pt-2 border-t border-line flex justify-between items-baseline">
            <span className="font-bold text-fg">Tổng cộng</span>
            <span className="mono text-section font-extrabold text-danger">
              {formatCurrencyVnd(order.totalAmount)}
            </span>
          </div>
        </div>

        {/* Status Timeline */}
        {order.histories && order.histories.length > 0 && (
          <div className="space-y-2.5">
            <h4 className="m-0 text-meta font-bold text-fg flex items-center gap-1.5">
              <Clock className="w-4 h-4 text-accent-strong" />
              <span>Lịch sử cập nhật đơn hàng</span>
            </h4>
            <div className="space-y-2 border-l-2 border-line pl-4 ml-2">
              {order.histories.map((h) => (
                <div key={h.id} className="relative space-y-0.5">
                  <span className="w-2.5 h-2.5 rounded-full bg-accent-strong absolute -left-[21px] top-1.5" />
                  <div className="flex items-center justify-between gap-2 flex-wrap">
                    <span className="font-bold text-fg">
                      {getOrderStatusLabel(h.toStatus)}
                    </span>
                    <span className="mono text-[11px] text-fg-subtle">
                      {formatDateTimeVi(h.createdAt)}
                    </span>
                  </div>
                  {h.note && <div className="text-fg-muted">{h.note}</div>}
                </div>
              ))}
            </div>
          </div>
        )}
      </div>
    </Modal>
  );
};
