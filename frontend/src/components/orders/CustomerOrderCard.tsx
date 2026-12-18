import React from 'react';
import { Link } from 'react-router-dom';
import {
  Ban,
  Eye,
  ImageOff,
  KeyRound,
  MapPin,
  Navigation,
  QrCode,
  ShieldCheck,
  Split,
  Star,
} from 'lucide-react';
import { Order, Store } from '@/types/models';
import { OrderStatus } from '@/types/enums';
import { OrderStatusBadge, PaymentStatusBadge, Badge } from '@/components/ui/Badge';
import { buildGoogleMapsDirectionsUrl } from '@/utils/geoDistance';
import {
  canOpenVietQrForOrder,
  formatCurrencyVnd,
  formatDateTimeVi,
  getOrderChannelLabel,
  getPaymentMethodLabel,
} from '@/utils/formatters';
import { formatVariantBadges } from '@/utils/variantAttributes';

const CANCELLABLE_STATUSES: OrderStatus[] = [
  'PENDING',
  'CONFIRMED',
  'PREPARING',
  'READY_FOR_PICKUP',
];

interface CustomerOrderCardProps {
  order: Order;
  storeObj?: Store;
  userLat: number;
  userLng: number;
  onOpenDetail: (orderId: number) => void;
  onOpenQr: (order: Order) => void;
  onRequestCancel: (order: Order) => void;
}

export const CustomerOrderCard: React.FC<CustomerOrderCardProps> = ({
  order,
  storeObj,
  userLat,
  userLng,
  onOpenDetail,
  onOpenQr,
  onRequestCancel,
}) => {
  const canCancel =
    order.canCustomerCancel ?? CANCELLABLE_STATUSES.includes(order.orderStatus);

  const showVietQrBtn = canOpenVietQrForOrder(order);

  return (
    <div
      className={`rounded-3xl border border-line bg-container p-5 space-y-4 shadow-sm ${
        order.orderStatus === 'COMPLETED'
          ? 'rail-success'
          : order.orderStatus === 'CANCELLED'
          ? 'rail-warning'
          : 'rail-info'
      }`}
    >
      {/* Card Header */}
      <div className="flex flex-wrap items-center justify-between gap-3 pb-3.5 border-b border-line">
        <div>
          <div className="flex items-center gap-2 flex-wrap">
            <span className="mono font-bold text-section text-fg">
              {order.orderCode}
            </span>
            <Badge tone="info">{getOrderChannelLabel(order.orderChannel)}</Badge>
            <OrderStatusBadge status={order.orderStatus} />
            <PaymentStatusBadge
              status={order.paymentStatus}
              actualPaymentMethod={order.actualPaymentMethod}
            />
            {order.isSplitParent && order.subOrders && order.subOrders.length > 0 && (
              <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-warning-tint text-warning text-[11px] font-bold">
                <Split className="w-3 h-3" />
                <span>Gồm {order.subOrders.length} kiện hàng</span>
              </span>
            )}
          </div>
          <div className="text-caption text-fg-muted mt-1.5 flex items-center gap-1.5 flex-wrap">
            <MapPin className="w-3.5 h-3.5 text-accent-strong shrink-0" />
            <span>
              {order.isSplitParent
                ? 'Điều phối đa chi nhánh'
                : `Cửa hàng phục vụ: `}
              {!order.isSplitParent && (
                <strong className="text-fg">{order.storeName}</strong>
              )}
            </span>
            <span>•</span>
            <span>Đặt lúc {formatDateTimeVi(order.createdAt)}</span>
          </div>

          {order.orderChannel === 'CLICK_AND_COLLECT' &&
            order.pickupCode &&
            order.orderStatus !== 'CANCELLED' && (
              <div className="mt-2 inline-flex flex-wrap items-center gap-2 px-3 py-1.5 rounded-xl bg-accent-tint border border-accent-strong/30 text-caption">
                <KeyRound className="w-3.5 h-3.5 text-accent-strong" />
                <span className="text-fg">
                  Mã nhận hàng tại quầy:{' '}
                  <strong className="mono text-accent-strong">{order.pickupCode}</strong>
                </span>
                {order.pickupHoldExpiresAt && order.orderStatus !== 'COMPLETED' && (
                  <span className="text-[11px] text-fg-muted">
                    (Giữ hàng đến {formatDateTimeVi(order.pickupHoldExpiresAt)})
                  </span>
                )}
              </div>
            )}
        </div>

        <div className="flex items-center gap-2 flex-wrap">
          {showVietQrBtn && (
            <button
              type="button"
              onClick={() => onOpenQr(order)}
              className="inline-flex items-center gap-1.5 h-9 px-3 rounded-xl bg-accent-tint border border-accent-strong/30 text-accent-strong text-caption font-semibold cursor-pointer"
            >
              <QrCode className="w-3.5 h-3.5" />
              <span>Mã QR thanh toán</span>
            </button>
          )}

          <button
            type="button"
            onClick={() => onOpenDetail(order.id)}
            className="inline-flex items-center gap-1.5 h-9 px-3 rounded-xl border border-line bg-muted/60 hover:bg-hover text-fg text-caption font-semibold cursor-pointer"
          >
            <Eye className="w-3.5 h-3.5" />
            <span>Xem chi tiết</span>
          </button>

          {canCancel && (
            <button
              type="button"
              onClick={() => onRequestCancel(order)}
              className="inline-flex items-center gap-1.5 h-9 px-3 rounded-xl border border-danger/30 bg-danger-tint text-danger text-caption font-semibold hover:opacity-90 cursor-pointer"
            >
              <Ban className="w-3.5 h-3.5" />
              <span>Hủy đơn</span>
            </button>
          )}

          {!order.isSplitParent &&
            (storeObj || (order.storeLatitude && order.storeLongitude)) && (
              <a
                href={buildGoogleMapsDirectionsUrl(
                  userLat,
                  userLng,
                  storeObj?.latitude || order.storeLatitude || 10.77,
                  storeObj?.longitude || order.storeLongitude || 106.7
                )}
                target="_blank"
                rel="noreferrer"
                className="inline-flex items-center gap-1.5 h-9 px-3 rounded-xl bg-primary text-on-primary shadow-button text-caption font-semibold no-underline"
              >
                <Navigation className="w-3.5 h-3.5" />
                <span>Đường đi</span>
              </a>
            )}
        </div>
      </div>

      {/* Items */}
      <div className="divide-y divide-line">
        {order.items.map((item) => {
          const variantBadges = formatVariantBadges(
            item.variantAttributesSnapshot
          );
          return (
            <div
              key={item.id}
              className="py-3 first:pt-0 last:pb-0 flex flex-col sm:flex-row sm:items-center justify-between gap-3 text-caption"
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
                  <div className="font-bold text-meta text-fg">
                    {item.productNameSnapshot}{' '}
                    <span className="text-fg-muted font-medium">
                      ({item.skuNameSnapshot})
                    </span>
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

                  <div className="text-fg-muted">
                    Số lượng:{' '}
                    <strong className="mono text-fg">x{item.quantity}</strong> • Đơn
                    giá:{' '}
                    <span className="mono">
                      {formatCurrencyVnd(item.unitPrice)}
                    </span>
                  </div>

                  {item.assignedImeis && item.assignedImeis.length > 0 && (
                    <div className="flex flex-wrap items-center gap-1.5 pt-1">
                      <span className="inline-flex items-center gap-1 text-[11px] font-semibold text-accent-strong">
                        <ShieldCheck className="w-3.5 h-3.5" />
                        <span>IMEI thiết bị:</span>
                      </span>
                      {item.assignedImeis.map((imei) =>
                        order.orderStatus === 'COMPLETED' ? (
                          <Link
                            key={imei}
                            to={`/warranty?imei=${imei}`}
                            className="mono text-[11px] px-2 py-0.5 rounded-md bg-accent-tint border border-accent-strong/30 text-accent-strong font-semibold no-underline hover:underline"
                            title="Bấm để xem thông tin bảo hành"
                          >
                            {imei}
                          </Link>
                        ) : (
                          <span
                            key={imei}
                            className="mono text-[11px] px-2 py-0.5 rounded-md bg-muted border border-line text-fg font-semibold"
                          >
                            {imei}
                          </span>
                        )
                      )}
                    </div>
                  )}
                </div>
              </div>

              <div className="flex sm:flex-col items-center sm:items-end justify-between gap-2 shrink-0">
                <div className="mono font-bold text-meta text-fg">
                  {formatCurrencyVnd(item.totalAmount)}
                </div>
                {order.orderStatus === 'COMPLETED' && item.productSlug && (
                  <Link
                    to={`/products/${item.productSlug}`}
                    className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-warning-tint text-warning text-[11.5px] font-bold no-underline hover:opacity-90"
                  >
                    <Star className="w-3 h-3 fill-warning" />
                    <span>Viết đánh giá</span>
                  </Link>
                )}
              </div>
            </div>
          );
        })}
      </div>

      {/* Footer Totals */}
      <div className="pt-3 border-t border-line flex flex-wrap items-center justify-between gap-2 text-caption">
        <div className="text-fg-muted">
          Thanh toán:{' '}
          <strong className="text-fg">
            {getPaymentMethodLabel(order.paymentMethod, order.orderChannel)}
          </strong>
          {order.shipment?.trackingCode && (
            <span className="ml-2">
              • Mã vận đơn:{' '}
              <strong className="mono text-fg">{order.shipment.trackingCode}</strong>
            </span>
          )}
        </div>
        <div className="flex items-baseline gap-2">
          <span className="text-fg-muted">Tổng cộng:</span>
          <span className="mono text-section font-extrabold text-danger">
            {formatCurrencyVnd(order.totalAmount)}
          </span>
        </div>
      </div>
    </div>
  );
};
