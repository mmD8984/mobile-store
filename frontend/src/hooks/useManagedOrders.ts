import { useCallback, useEffect, useState } from 'react';
import { Order } from '@/types/models';
import { OrderStatus } from '@/types/enums';
import { orderService } from '@/services/orderService';
import { posAndInventoryService } from '@/services/posAndInventoryService';
import { getApiErrorMessage } from '@/services/apiClient';
import { useUiStore } from '@/store/useUiStore';
import { canOpenVietQrForOrder, getOrderStatusLabel } from '@/utils/formatters';

export interface UseManagedOrdersOptions {
  lockedStoreId?: number;
}

export function useManagedOrders({ lockedStoreId }: UseManagedOrdersOptions = {}) {
  const showToast = useUiStore((s) => s.showToast);

  const [storeFilter, setStoreFilter] = useState<number | undefined>(lockedStoreId);
  const [channelFilter, setChannelFilter] = useState<string>('ALL');
  const [statusFilter, setStatusFilter] = useState<string>('ALL');
  const [paymentFilter, setPaymentFilter] = useState<string>('ALL');
  const [keyword, setKeyword] = useState('');

  const [orders, setOrders] = useState<Order[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);

  const [selectedOrder, setSelectedOrder] = useState<Order | null>(null);
  const [serialInputs, setSerialInputs] = useState<Record<number, string>>({});
  const [suggestedSerials, setSuggestedSerials] = useState<Record<number, string[]>>({});
  const [actionBusy, setActionBusy] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);

  useEffect(() => {
    if (lockedStoreId !== undefined) {
      setStoreFilter(lockedStoreId);
    }
  }, [lockedStoreId]);

  const fetchOrders = useCallback(async (silent: boolean) => {
    if (!silent) {
      setIsLoading(true);
    }
    setLoadError(null);
    try {
      const list = await orderService.getManagedOrders({
        storeId: lockedStoreId !== undefined ? lockedStoreId : storeFilter,
        orderChannel: channelFilter,
        orderStatus: statusFilter,
        paymentStatus: paymentFilter,
        keyword,
      });
      setOrders(list);
    } catch (err) {
      if (!silent) {
        const msg = getApiErrorMessage(err, 'Không thể tải danh sách đơn hàng.');
        setLoadError(msg);
      }
    } finally {
      if (!silent) {
        setIsLoading(false);
      }
    }
  }, [lockedStoreId, storeFilter, channelFilter, statusFilter, paymentFilter, keyword]);

  const loadOrders = useCallback(() => fetchOrders(false), [fetchOrders]);
  const reloadOrdersSilently = useCallback(() => fetchOrders(true), [fetchOrders]);

  useEffect(() => {
    fetchOrders(false);
  }, [fetchOrders]);

  // Đồng bộ tự động khi có đơn đang chờ quét VietQR (Phương thức 1 hoặc Phương thức 4)
  const hasWatchableQrOrder = orders.some((o) => canOpenVietQrForOrder(o));
  useEffect(() => {
    if (!hasWatchableQrOrder) return;
    const interval = window.setInterval(() => {
      fetchOrders(true);
    }, 4000);
    return () => window.clearInterval(interval);
  }, [hasWatchableQrOrder, fetchOrders]);

  const openOrderDetail = useCallback(
    async (orderId: number) => {
      setActionError(null);
      setSuggestedSerials({});
      try {
        const detail = await orderService.getManagedOrderDetail(orderId);
        setSelectedOrder(detail);
      } catch (err) {
        showToast(getApiErrorMessage(err, 'Không thể mở chi tiết đơn hàng.'), 'warning');
      }
    },
    [showToast]
  );

  const closeOrderDetail = useCallback(() => {
    setSelectedOrder(null);
    setActionError(null);
    setSuggestedSerials({});
  }, []);

  const loadSerialSuggestions = useCallback(
    async (skuId: number, storeId: number) => {
      try {
        const serials = await posAndInventoryService.getInStockSerials(skuId, storeId);
        setSuggestedSerials((prev) => ({ ...prev, [skuId]: serials.slice(0, 12) }));
      } catch (err) {
        showToast(getApiErrorMessage(err, 'Không thể tải danh sách IMEI gợi ý.'), 'warning');
      }
    },
    [showToast]
  );

  const assignSerial = useCallback(
    async (orderItemId: number, imeiOverride?: string) => {
      if (!selectedOrder) return;
      const imei = (imeiOverride ?? serialInputs[orderItemId] ?? '').trim();
      if (!imei) return;

      setActionBusy(true);
      setActionError(null);
      try {
        const updated = await orderService.scanAssignSerial(
          selectedOrder.id,
          orderItemId,
          imei
        );
        setSelectedOrder(updated);
        setSerialInputs((prev) => ({ ...prev, [orderItemId]: '' }));
        showToast(`Đã gán mã IMEI ${imei} cho sản phẩm.`, 'success');
        loadOrders();
      } catch (err) {
        setActionError(getApiErrorMessage(err));
      } finally {
        setActionBusy(false);
      }
    },
    [selectedOrder, serialInputs, showToast, loadOrders]
  );

  const removeSerial = useCallback(
    async (orderItemId: number, imei: string) => {
      if (!selectedOrder) return;
      setActionBusy(true);
      setActionError(null);
      try {
        const updated = await orderService.removeAssignedSerial(
          selectedOrder.id,
          orderItemId,
          imei
        );
        setSelectedOrder(updated);
        showToast(`Đã gỡ mã IMEI ${imei} về lại kho.`, 'info');
        loadOrders();
      } catch (err) {
        setActionError(getApiErrorMessage(err));
      } finally {
        setActionBusy(false);
      }
    },
    [selectedOrder, showToast, loadOrders]
  );

  const transitionStatus = useCallback(
    async (nextStatus: OrderStatus, noteText?: string) => {
      if (!selectedOrder) return;
      setActionBusy(true);
      setActionError(null);
      try {
        const updated = await orderService.updateManagedOrderStatus(
          selectedOrder.id,
          nextStatus,
          noteText || `Cập nhật trạng thái đơn sang ${getOrderStatusLabel(nextStatus)}`
        );
        setSelectedOrder(updated);
        showToast(
          `Đơn ${updated.orderCode} đã chuyển sang "${getOrderStatusLabel(updated.orderStatus)}".`,
          'success'
        );
        loadOrders();
      } catch (err) {
        setActionError(getApiErrorMessage(err));
      } finally {
        setActionBusy(false);
      }
    },
    [selectedOrder, showToast, loadOrders]
  );

  const confirmReturnRestock = useCallback(
    async (scannedImeis: string[], note: string): Promise<boolean> => {
      if (!selectedOrder) return false;
      setActionBusy(true);
      setActionError(null);
      try {
        const updated = await orderService.confirmReturnRestock(
          selectedOrder.id,
          scannedImeis,
          note.trim()
        );
        setSelectedOrder(updated);
        showToast(
          `Đã nhận lại hàng về kho và hủy đơn ${updated.orderCode}.`,
          'success'
        );
        loadOrders();
        return true;
      } catch (err) {
        setActionError(getApiErrorMessage(err));
        return false;
      } finally {
        setActionBusy(false);
      }
    },
    [selectedOrder, showToast, loadOrders]
  );

  const confirmBankTransfer = useCallback(
    async (gatewayTransactionId?: string, note?: string): Promise<boolean> => {
      if (!selectedOrder) return false;
      setActionBusy(true);
      setActionError(null);
      try {
        const updated = await orderService.confirmBankTransferPayment(
          selectedOrder.id,
          gatewayTransactionId?.trim() || `FT-${Date.now()}`,
          note?.trim() || 'Đã đối soát và xác nhận nhận đủ tiền chuyển khoản'
        );
        setSelectedOrder(updated);
        showToast(`Đã xác nhận thanh toán cho đơn ${updated.orderCode}.`, 'success');
        reloadOrdersSilently();
        return true;
      } catch (err) {
        setActionError(getApiErrorMessage(err));
        return false;
      } finally {
        setActionBusy(false);
      }
    },
    [selectedOrder, showToast, reloadOrdersSilently]
  );

  const confirmInStoreCashPayment = useCallback(
    async (note?: string): Promise<boolean> => {
      if (!selectedOrder) return false;
      setActionBusy(true);
      setActionError(null);
      try {
        const res = await orderService.confirmInStoreCashPayment(selectedOrder.id, note);
        setSelectedOrder(res.order);
        showToast(res.infoMessage, res.alreadyPaid ? 'info' : 'success');
        reloadOrdersSilently();
        return true;
      } catch (err) {
        setActionError(getApiErrorMessage(err));
        return false;
      } finally {
        setActionBusy(false);
      }
    },
    [selectedOrder, showToast, reloadOrdersSilently]
  );

  const syncSelectedOrderFromLive = useCallback(
    (updated: Order) => {
      setSelectedOrder(updated);
      setOrders((prev) =>
        prev.map((row) => (row.id === updated.id ? { ...row, ...updated } : row))
      );
      reloadOrdersSilently();
    },
    [reloadOrdersSilently]
  );

  const processRefund = useCallback(
    async (payload: {
      refundType: 'REFUNDED' | 'PARTIALLY_REFUNDED';
      refundAmount?: number;
      bankReferenceCode?: string;
      note: string;
    }): Promise<boolean> => {
      if (!selectedOrder) return false;
      setActionBusy(true);
      setActionError(null);
      try {
        const updated = await orderService.processOrderRefund(selectedOrder.id, payload);
        setSelectedOrder(updated);
        showToast(`Đã ghi nhận hoàn tiền cho đơn ${updated.orderCode}.`, 'success');
        loadOrders();
        return true;
      } catch (err) {
        setActionError(getApiErrorMessage(err));
        return false;
      } finally {
        setActionBusy(false);
      }
    },
    [selectedOrder, showToast, loadOrders]
  );

  const pushTo3pl = useCallback(
    async (carrierCode: 'GHN' | 'GHTK') => {
      if (!selectedOrder) return;
      setActionBusy(true);
      setActionError(null);
      try {
        const updated = await orderService.pushOrderTo3pl(
          selectedOrder.id,
          carrierCode,
          true
        );
        setSelectedOrder(updated);
        showToast(
          `Đã tạo vận đơn ${carrierCode} (${
            updated.shipment?.trackingCode || ''
          }) và chuyển sang Đang giao hàng!`,
          'success'
        );
        loadOrders();
      } catch (err) {
        setActionError(getApiErrorMessage(err));
      } finally {
        setActionBusy(false);
      }
    },
    [selectedOrder, showToast, loadOrders]
  );

  return {
    storeFilter,
    setStoreFilter,
    channelFilter,
    setChannelFilter,
    statusFilter,
    setStatusFilter,
    paymentFilter,
    setPaymentFilter,
    keyword,
    setKeyword,
    orders,
    isLoading,
    loadError,
    loadOrders,
    selectedOrder,
    openOrderDetail,
    closeOrderDetail,
    serialInputs,
    setSerialInputs,
    suggestedSerials,
    loadSerialSuggestions,
    actionBusy,
    actionError,
    setActionError,
    assignSerial,
    removeSerial,
    transitionStatus,
    confirmReturnRestock,
    confirmBankTransfer,
    confirmInStoreCashPayment,
    syncSelectedOrderFromLive,
    processRefund,
    pushTo3pl,
  };
}
