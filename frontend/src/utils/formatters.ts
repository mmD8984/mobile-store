import {
  OrderChannel,
  OrderStatus,
  PaymentMethod,
  PaymentStatus,
  ProductType,
} from '@/types/enums';
import type { Order } from '@/types/models';

export function formatCurrencyVnd(amount: number): string {
  return new Intl.NumberFormat('vi-VN', {
    style: 'currency',
    currency: 'VND',
    maximumFractionDigits: 0,
  }).format(amount || 0);
}

export function formatDateTimeVi(isoOrText?: string | null): string {
  if (!isoOrText) return '—';
  const d = new Date(isoOrText);
  if (Number.isNaN(d.getTime())) return isoOrText;
  return new Intl.DateTimeFormat('vi-VN', {
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  }).format(d);
}

export function formatDistanceKm(distanceKm: number): string {
  if (distanceKm < 1) {
    return `${Math.round(distanceKm * 1000)} m`;
  }
  return `${distanceKm.toFixed(1)} km`;
}

export function getProductTypeLabel(type: ProductType | string): string {
  switch (type) {
    case 'PHONE':
      return 'Điện thoại';
    case 'COMPONENT':
      return 'Linh kiện';
    case 'ACCESSORY':
      return 'Phụ kiện';
    default:
      return type;
  }
}

export function getOrderChannelLabel(channel: OrderChannel | string): string {
  switch (channel) {
    case 'DELIVERY':
      return 'Giao tận nơi';
    case 'CLICK_AND_COLLECT':
      return 'Nhận tại cửa hàng';
    case 'IN_STORE_POS':
      return 'Mua tại quầy';
    default:
      return channel;
  }
}

export function getOrderStatusLabel(status: OrderStatus | string): string {
  const labels: Record<string, string> = {
    PENDING: 'Chờ xác nhận',
    CONFIRMED: 'Đã xác nhận',
    PREPARING: 'Đang đóng gói',
    READY_FOR_PICKUP: 'Sẵn sàng nhận tại quầy',
    SHIPPING: 'Đang giao hàng',
    DELIVERY_FAILED: 'Giao chưa thành công',
    COMPLETED: 'Hoàn tất',
    CANCELLED: 'Đã hủy',
    RETURNED_RMA: 'Đã đổi trả bảo hành',
  };
  return labels[status] || status;
}

export function getPaymentMethodLabel(
  method: PaymentMethod | string,
  orderChannel?: OrderChannel | string
): string {
  if (method === 'COD' && orderChannel === 'CLICK_AND_COLLECT') {
    return 'Thanh toán khi đến nhận tại cửa hàng';
  }
  const labels: Record<string, string> = {
    COD: 'Thanh toán khi nhận hàng (COD)',
    VIETQR: 'Chuyển khoản QR ngân hàng',
    CASH: 'Tiền mặt tại quầy',
  };
  return labels[method] || method;
}

export function getActualPaymentMethodLabel(
  actualMethod?: string | null
): string | null {
  if (!actualMethod) return null;
  const labels: Record<string, string> = {
    CASH: 'Tiền mặt',
    BANK_TRANSFER: 'Chuyển khoản',
  };
  return labels[actualMethod] || actualMethod;
}

export function getPaymentStatusDisplayLabel(
  status: PaymentStatus | string,
  actualMethod?: string | null
): string {
  if (status === 'PAID') {
    if (actualMethod === 'CASH') {
      return 'Đã thanh toán – Tiền mặt';
    }
    if (actualMethod === 'BANK_TRANSFER') {
      return 'Đã thanh toán – Chuyển khoản';
    }
  }
  return getPaymentStatusLabel(status);
}

export function isClickCollectPayAtStoreOrder(order?: Order | null): boolean {
  return Boolean(
    order &&
      order.orderChannel === 'CLICK_AND_COLLECT' &&
      order.paymentMethod === 'COD'
  );
}

export function isOrderExpiredForQr(
  order?: Order | null,
  nowMs: number = Date.now()
): boolean {
  if (!order) return true;
  if (['CANCELLED', 'COMPLETED', 'RETURNED_RMA'].includes(order.orderStatus)) {
    return true;
  }
  if (isClickCollectPayAtStoreOrder(order)) {
    if (!order.pickupHoldExpiresAt) return false;
    const exp = Date.parse(order.pickupHoldExpiresAt);
    return !Number.isNaN(exp) && exp <= nowMs;
  }
  if (order.paymentMethod === 'VIETQR') {
    const iso = order.paymentInfo?.expiresAt || order.paymentExpiresAt;
    if (!iso) return false;
    const exp = Date.parse(iso);
    return !Number.isNaN(exp) && exp <= nowMs;
  }
  return false;
}

export function canOpenVietQrForOrder(
  order?: Order | null,
  nowMs: number = Date.now()
): boolean {
  if (!order) return false;
  if (order.vietqrEligible === false) return false;
  const supportsQr =
    order.paymentMethod === 'VIETQR' || isClickCollectPayAtStoreOrder(order);
  const unpaid =
    order.paymentStatus === 'UNPAID' || order.paymentStatus === 'PENDING';
  return (
    supportsQr &&
    unpaid &&
    !isOrderExpiredForQr(order, nowMs) &&
    Boolean(order.paymentInfo?.vietqrImageUrl)
  );
}

export function getPaymentStatusLabel(status: PaymentStatus | string): string {
  const labels: Record<string, string> = {
    UNPAID: 'Chưa thanh toán',
    PENDING: 'Chờ xác nhận thanh toán',
    PAID: 'Đã thanh toán',
    FAILED: 'Thanh toán chưa thành công',
    REFUND_PENDING: 'Chờ hoàn tiền',
    PARTIALLY_REFUNDED: 'Hoàn tiền một phần',
    REFUNDED: 'Đã hoàn tiền',
  };
  return labels[status] || status;
}

export function getInventoryTxTypeLabel(type: string): string {
  const labels: Record<string, string> = {
    GOODS_RECEIPT_IN: 'Nhập hàng vào kho',
    ORDER_RESERVE: 'Giữ hàng cho đơn đặt',
    ORDER_RELEASE: 'Hoàn trả hàng giữ chỗ',
    ORDER_RELEASE_RESERVE: 'Hoàn trả hàng giữ chỗ',
    ORDER_FULFILL_DEDUCT: 'Xuất kho giao đơn hàng',
    POS_SALE_OUT: 'Bán trực tiếp tại quầy',
    POS_DIRECT_DEDUCT: 'Bán trực tiếp tại quầy',
    TRANSFER_HOLD_LOCK: 'Khóa giữ điều chuyển kho',
    TRANSFER_SHIP_OUT: 'Xuất điều chuyển liên chi nhánh',
    TRANSFER_RECEIVE_IN: 'Nhận điều chuyển liên chi nhánh',
    RETURN_RESTOCK: 'Nhận lại hàng giao thất bại',
    STOCKTAKE_ADJUST: 'Điều chỉnh kiểm kê',
    RMA_DEFECTIVE_IN: 'Thu hồi máy lỗi bảo hành',
    RMA_DEFECTIVE_RETURN: 'Thu hồi máy lỗi bảo hành',
    RMA_REPLACE_OUT: 'Xuất máy đổi bảo hành',
    RMA_REPLACEMENT_ISSUE: 'Xuất máy đổi bảo hành',
  };
  return labels[type] || type;
}

export function isStoreCurrentlyOpen(
  isActive: boolean,
  openTime?: string,
  closeTime?: string
): boolean {
  if (!isActive) return false;
  if (!openTime || !closeTime) return true;
  const parseMinutes = (t: string): number | null => {
    const parts = t.trim().split(':');
    if (parts.length < 2) return null;
    const h = Number(parts[0]);
    const m = Number(parts[1]);
    if (Number.isNaN(h) || Number.isNaN(m)) return null;
    return h * 60 + m;
  };
  const openMin = parseMinutes(openTime);
  const closeMin = parseMinutes(closeTime);
  if (openMin === null || closeMin === null) return true;
  const now = new Date();
  const curMin = now.getHours() * 60 + now.getMinutes();
  return curMin >= openMin && curMin <= closeMin;
}

export function buildVietQrIoFallbackUrl(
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

export function formatRemainingMmSs(remainingMs: number): string {
  const totalSec = Math.max(0, Math.floor(remainingMs / 1000));
  const mins = Math.floor(totalSec / 60);
  const secs = totalSec % 60;
  return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
}
