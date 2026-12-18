import React, { useCallback, useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight, Search, ShoppingBag, X } from 'lucide-react';
import { Order } from '@/types/models';
import { OrderStatus } from '@/types/enums';
import { orderService } from '@/services/orderService';
import { getApiErrorMessage } from '@/services/apiClient';
import { useLocationStore } from '@/store/useLocationStore';
import { useCatalogStore } from '@/store/useCatalogStore';
import { useUiStore } from '@/store/useUiStore';
import { canOpenVietQrForOrder } from '@/utils/formatters';
import { CustomerOrderCard } from '@/components/orders/CustomerOrderCard';
import { CustomerOrderDetailModal } from '@/components/orders/CustomerOrderDetailModal';
import { CancelOrderModal } from '@/components/orders/CancelOrderModal';
import { VietQrModal } from '@/components/cart/VietQrModal';
import { EmptyState, LoadingState } from '@/components/ui/StateViews';

export const CustomerOrdersPage: React.FC = () => {
  const { latitude, longitude } = useLocationStore();
  const stores = useCatalogStore((s) => s.stores);
  const fetchCatalog = useCatalogStore((s) => s.fetchCatalog);
  const showToast = useUiStore((s) => s.showToast);

  const [orders, setOrders] = useState<Order[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [statusFilter, setStatusFilter] = useState<OrderStatus | 'ALL'>('ALL');
  const [searchKeyword, setSearchKeyword] = useState('');

  const [detailOrder, setDetailOrder] = useState<Order | null>(null);
  const [qrOrder, setQrOrder] = useState<Order | null>(null);
  const [cancellingOrder, setCancellingOrder] = useState<Order | null>(null);
  const [cancelBusy, setCancelBusy] = useState(false);
  const [cancelError, setCancelError] = useState<string | null>(null);

  const searchKeywordRef = useRef(searchKeyword);
  searchKeywordRef.current = searchKeyword;

  const loadOrders = useCallback(
    async (overrideKeyword?: string) => {
      setIsLoading(true);
      try {
        const kw =
          overrideKeyword !== undefined
            ? overrideKeyword
            : searchKeywordRef.current;
        const data = await orderService.getMyOrders(statusFilter, kw);
        setOrders(data);
      } catch (err) {
        showToast(
          getApiErrorMessage(err, 'Không thể tải danh sách đơn hàng.'),
          'warning'
        );
      } finally {
        setIsLoading(false);
      }
    },
    [statusFilter, showToast]
  );

  useEffect(() => {
    loadOrders();
  }, [loadOrders]);

  const hasWatchableUnpaidQr = orders.some((o) => canOpenVietQrForOrder(o));
  const detailOrderId = detailOrder?.id;
  const hasWatchableDetailQr = Boolean(
    detailOrder && canOpenVietQrForOrder(detailOrder)
  );
  useEffect(() => {
    if (!hasWatchableUnpaidQr && !hasWatchableDetailQr) {
      return;
    }

    let stopped = false;
    const pollSync = async () => {
      try {
        const latestList = await orderService.getMyOrders(
          statusFilter,
          searchKeyword
        );
        if (stopped) return;
        setOrders(latestList);

        if (detailOrderId) {
          const latestDetail = await orderService.getMyOrderDetail(
            detailOrderId
          );
          if (stopped) return;
          setDetailOrder(latestDetail);
        }
      } catch {
        return;
      }
    };

    const interval = window.setInterval(pollSync, 3500);
    return () => {
      stopped = true;
      window.clearInterval(interval);
    };
  }, [
    hasWatchableUnpaidQr,
    hasWatchableDetailQr,
    detailOrderId,
    statusFilter,
    searchKeyword,
  ]);

  const openOrderDetail = async (orderId: number) => {
    try {
      const full = await orderService.getMyOrderDetail(orderId);
      setDetailOrder(full);
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    }
  };

  const handleConfirmCancel = async (reason: string) => {
    if (!cancellingOrder) return;
    if (reason.trim().length < 3) {
      setCancelError('Vui lòng nhập lý do hủy đơn (tối thiểu 3 ký tự).');
      return;
    }

    setCancelBusy(true);
    setCancelError(null);
    try {
      const updated = await orderService.cancelMyOrder(
        cancellingOrder.id,
        reason.trim()
      );
      setCancellingOrder(null);
      await loadOrders();
      fetchCatalog(true);
      if (detailOrder && detailOrder.id === updated.id) {
        setDetailOrder(updated);
      }

      if (updated.paymentStatus === 'REFUND_PENDING') {
        showToast(
          `Đã hủy đơn ${updated.orderCode}. Yêu cầu hoàn tiền đã được ghi nhận.`,
          'info'
        );
      } else {
        showToast(`Đã hủy đơn hàng ${updated.orderCode}.`, 'success');
      }
    } catch (err) {
      setCancelError(getApiErrorMessage(err, 'Không thể hủy đơn hàng này.'));
    } finally {
      setCancelBusy(false);
    }
  };

  const filterTabs: Array<{ value: OrderStatus | 'ALL'; label: string }> = [
    { value: 'ALL', label: 'Tất cả' },
    { value: 'PENDING', label: 'Chờ xác nhận' },
    { value: 'PREPARING', label: 'Đang đóng gói' },
    { value: 'READY_FOR_PICKUP', label: 'Chờ nhận tại shop' },
    { value: 'SHIPPING', label: 'Đang giao hàng' },
    { value: 'DELIVERY_FAILED', label: 'Giao chưa thành công' },
    { value: 'COMPLETED', label: 'Hoàn tất' },
    { value: 'CANCELLED', label: 'Đã hủy' },
  ];

  return (
    <div className="space-y-5">
      <div className="flex items-center justify-between gap-3 flex-wrap">
        <div className="flex items-center gap-2.5">
          <h1 className="m-0 text-title font-bold text-fg">Đơn hàng của tôi</h1>
          <span className="mono text-caption px-2.5 py-0.5 rounded-lg bg-muted border border-line text-fg-muted font-semibold">
            {orders.length} đơn
          </span>
        </div>
      </div>

      <div className="rounded-3xl border border-line bg-container p-4 flex flex-col lg:flex-row lg:items-center justify-between gap-3 shadow-sm">
        <div className="flex items-center gap-1.5 flex-wrap">
          {filterTabs.map((tab) => {
            const active = statusFilter === tab.value;
            return (
              <button
                key={tab.value}
                type="button"
                onClick={() => setStatusFilter(tab.value)}
                className={`h-9 px-3 rounded-xl text-caption font-semibold border transition-colors cursor-pointer ${
                  active
                    ? 'bg-primary text-on-primary border-primary shadow-sm'
                    : 'bg-muted/50 text-fg-muted border-line hover:text-fg'
                }`}
              >
                {tab.label}
              </button>
            );
          })}
        </div>

        <form
          onSubmit={(e) => {
            e.preventDefault();
            loadOrders();
          }}
          className="relative w-full lg:w-72"
        >
          <Search className="w-4 h-4 text-fg-subtle absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
          <input
            type="text"
            value={searchKeyword}
            onChange={(e) => setSearchKeyword(e.target.value)}
            placeholder="Tìm theo mã đơn hàng..."
            className="w-full h-9 pl-9 pr-16 rounded-xl border border-line bg-muted/50 focus:bg-container focus:border-fg text-caption text-fg outline-none"
          />
          {searchKeyword && (
            <button
              type="button"
              onClick={() => {
                setSearchKeyword('');
                loadOrders('');
              }}
              className="absolute right-12 top-1/2 -translate-y-1/2 text-fg-subtle hover:text-fg cursor-pointer"
            >
              <X className="w-3.5 h-3.5" />
            </button>
          )}
          <button
            type="submit"
            className="absolute right-1.5 top-1/2 -translate-y-1/2 px-2.5 py-1 rounded-lg bg-primary text-on-primary text-[11px] font-semibold cursor-pointer"
          >
            Tìm
          </button>
        </form>
      </div>

      {isLoading ? (
        <LoadingState message="Đang tải danh sách đơn hàng..." rows={3} />
      ) : orders.length === 0 ? (
        <EmptyState
          icon={<ShoppingBag className="w-6 h-6" />}
          title="Chưa có đơn hàng phù hợp"
          description="Bạn chưa có đơn đặt hàng nào ở trạng thái này."
          action={
            <Link
              to="/"
              className="inline-flex items-center gap-1.5 h-10 px-4 rounded-xl bg-primary text-on-primary text-caption font-semibold no-underline shadow-button"
            >
              <span>Khám phá sản phẩm</span>
              <ArrowRight className="w-4 h-4" />
            </Link>
          }
        />
      ) : (
        <div className="space-y-4">
          {orders.map((order) => (
            <CustomerOrderCard
              key={order.id}
              order={order}
              storeObj={stores.find((s) => s.id === order.storeId)}
              userLat={latitude}
              userLng={longitude}
              onOpenDetail={openOrderDetail}
              onOpenQr={setQrOrder}
              onRequestCancel={(ord) => {
                setCancellingOrder(ord);
                setCancelError(null);
              }}
            />
          ))}
        </div>
      )}

      <CustomerOrderDetailModal
        order={detailOrder}
        onClose={() => {
          if (!qrOrder) setDetailOrder(null);
        }}
        onOpenQr={setQrOrder}
      />

      <CancelOrderModal
        order={cancellingOrder}
        isBusy={cancelBusy}
        error={cancelError}
        onClose={() => setCancellingOrder(null)}
        onConfirm={handleConfirmCancel}
      />

      <VietQrModal
        order={qrOrder}
        onClose={() => setQrOrder(null)}
        onOrderPaid={(paidOrder) => {
          setQrOrder(paidOrder);
          loadOrders();
          fetchCatalog(true);
          if (detailOrder && detailOrder.id === paidOrder.id) {
            setDetailOrder(paidOrder);
          }
        }}
      />
    </div>
  );
};
