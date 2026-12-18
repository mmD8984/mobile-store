import React from 'react';
import { RefreshCw, Search, Store as StoreIcon } from 'lucide-react';
import { Store } from '@/types/models';
import { Button } from '@/components/ui/Button';

interface OrderFilterBarProps {
  stores: Store[];
  lockedStoreId?: number;
  storeFilter?: number;
  onStoreFilterChange: (storeId?: number) => void;
  channelFilter: string;
  onChannelFilterChange: (channel: string) => void;
  statusFilter: string;
  onStatusFilterChange: (status: string) => void;
  paymentFilter: string;
  onPaymentFilterChange: (payment: string) => void;
  keyword: string;
  onKeywordChange: (val: string) => void;
  onRefresh: () => void;
}

export const OrderFilterBar: React.FC<OrderFilterBarProps> = ({
  stores,
  lockedStoreId,
  storeFilter,
  onStoreFilterChange,
  channelFilter,
  onChannelFilterChange,
  statusFilter,
  onStatusFilterChange,
  paymentFilter,
  onPaymentFilterChange,
  keyword,
  onKeywordChange,
  onRefresh,
}) => {
  const lockedStoreName =
    lockedStoreId !== undefined
      ? stores.find((s) => s.id === lockedStoreId)?.name ||
        `Cửa hàng #${lockedStoreId}`
      : null;

  return (
    <div className="rounded-3xl border border-line bg-container p-4 flex flex-wrap items-center justify-between gap-3 shadow-sm">
      <div className="flex flex-wrap items-center gap-2">
        {lockedStoreId === undefined ? (
          <select
            aria-label="Chọn cửa hàng"
            value={storeFilter ?? ''}
            onChange={(e) =>
              onStoreFilterChange(
                e.target.value ? Number(e.target.value) : undefined
              )
            }
            className="h-9 px-3 rounded-xl border border-line bg-muted/50 text-caption font-semibold text-fg outline-none cursor-pointer"
          >
            <option value="">Tất cả cửa hàng</option>
            {stores.map((st) => (
              <option key={st.id} value={st.id}>
                {st.name}
              </option>
            ))}
          </select>
        ) : (
          <span className="inline-flex items-center gap-1.5 h-9 px-3 rounded-xl bg-accent-tint border border-accent-strong/30 text-caption font-bold text-accent-strong">
            <StoreIcon className="w-3.5 h-3.5" />
            <span>{lockedStoreName}</span>
          </span>
        )}

        <select
          aria-label="Kênh mua hàng"
          value={channelFilter}
          onChange={(e) => onChannelFilterChange(e.target.value)}
          className="h-9 px-3 rounded-xl border border-line bg-muted/50 text-caption font-semibold text-fg outline-none cursor-pointer"
        >
          <option value="ALL">Mọi kênh mua</option>
          <option value="DELIVERY">Giao tận nơi</option>
          <option value="IN_STORE_POS">Mua tại quầy</option>
        </select>

        <select
          aria-label="Trạng thái đơn hàng"
          value={statusFilter}
          onChange={(e) => onStatusFilterChange(e.target.value)}
          className="h-9 px-3 rounded-xl border border-line bg-muted/50 text-caption font-semibold text-fg outline-none cursor-pointer"
        >
          <option value="ALL">Mọi trạng thái đơn</option>
          <option value="PENDING">Chờ xác nhận</option>
          <option value="CONFIRMED">Đã xác nhận</option>
          <option value="PREPARING">Đang đóng gói</option>
          <option value="SHIPPING">Đang giao hàng</option>
          <option value="DELIVERY_FAILED">Giao chưa thành công</option>
          <option value="COMPLETED">Hoàn tất</option>
          <option value="CANCELLED">Đã hủy</option>
        </select>

        <select
          aria-label="Trạng thái thanh toán"
          value={paymentFilter}
          onChange={(e) => onPaymentFilterChange(e.target.value)}
          className="h-9 px-3 rounded-xl border border-line bg-muted/50 text-caption font-semibold text-fg outline-none cursor-pointer"
        >
          <option value="ALL">Mọi thanh toán</option>
          <option value="UNPAID">Chưa thanh toán</option>
          <option value="PENDING">Chờ xác nhận chuyển khoản</option>
          <option value="PAID">Đã thanh toán</option>
          <option value="REFUND_PENDING">Chờ hoàn tiền</option>
          <option value="REFUNDED">Đã hoàn tiền</option>
        </select>
      </div>

      <div className="flex items-center gap-2">
        <div className="relative">
          <Search className="w-4 h-4 text-fg-subtle absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
          <input
            type="text"
            value={keyword}
            onChange={(e) => onKeywordChange(e.target.value)}
            placeholder="Mã đơn, tên hoặc SĐT khách..."
            className="h-9 pl-9 pr-3 w-56 rounded-xl border border-line bg-muted/50 focus:bg-container focus:border-fg text-caption text-fg outline-none"
          />
        </div>
        <Button
          variant="outline"
          size="sm"
          onClick={onRefresh}
          leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
        >
          Làm mới
        </Button>
      </div>
    </div>
  );
};
