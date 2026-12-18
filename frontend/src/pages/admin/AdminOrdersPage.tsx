import React, { useMemo, useState } from 'react';
import { CheckCircle2, ClipboardList, Clock, RotateCcw } from 'lucide-react';
import { useCatalogStore } from '@/store/useCatalogStore';
import { useManagedOrders } from '@/hooks/useManagedOrders';
import { OrderFilterBar } from '@/components/operations/OrderFilterBar';
import { ManagedOrdersTable } from '@/components/operations/ManagedOrdersTable';
import { OrderFulfillmentModal } from '@/components/operations/OrderFulfillmentModal';
import { ReturnRestockModal } from '@/components/operations/ReturnRestockModal';
import { ProcessRefundModal } from '@/components/operations/ProcessRefundModal';
import { ErrorState } from '@/components/ui/StateViews';
import { formatCurrencyVnd } from '@/utils/formatters';

export const AdminOrdersPage: React.FC = () => {
  const stores = useCatalogStore((s) => s.stores);

  const {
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
    assignSerial,
    removeSerial,
    transitionStatus,
    confirmReturnRestock,
    confirmBankTransfer,
    confirmInStoreCashPayment,
    syncSelectedOrderFromLive,
    processRefund,
    pushTo3pl,
  } = useManagedOrders();

  const [returnModalOpen, setReturnModalOpen] = useState(false);
  const [refundModalOpen, setRefundModalOpen] = useState(false);

  const metrics = useMemo(() => {
    const pendingCount = orders.filter(
      (o) =>
        !o.isSplitParent &&
        (o.orderStatus === 'PENDING' ||
          o.orderStatus === 'PREPARING' ||
          o.orderStatus === 'READY_FOR_PICKUP')
    ).length;
    const completedRevenue = orders
      .filter((o) => !o.isSplitParent && o.orderStatus === 'COMPLETED')
      .reduce(
        (sum, o) => sum + Math.max(0, o.totalAmount - (o.refundedAmount || 0)),
        0
      );
    const refundPendingCount = orders.filter(
      (o) => o.paymentStatus === 'REFUND_PENDING'
    ).length;
    return {
      total: orders.filter((o) => !o.isSplitParent).length,
      pendingCount,
      completedRevenue,
      refundPendingCount,
    };
  }, [orders]);

  return (
    <div className="space-y-5">
      {/* Summary KPIs */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3.5">
        <div className="rounded-2xl border border-line bg-container p-4 flex items-center justify-between">
          <div>
            <div className="text-caption text-fg-muted">Tổng số đơn hàng</div>
            <div className="mt-1 text-kpi mono text-fg">{metrics.total}</div>
          </div>
          <div className="w-10 h-10 rounded-xl bg-muted text-fg flex items-center justify-center">
            <ClipboardList className="w-5 h-5" />
          </div>
        </div>

        <div className="rounded-2xl border border-line bg-container p-4 flex items-center justify-between">
          <div>
            <div className="text-caption text-fg-muted">Đơn cần xử lý</div>
            <div className="mt-1 text-kpi mono text-info">
              {metrics.pendingCount}
            </div>
          </div>
          <div className="w-10 h-10 rounded-xl bg-info-tint text-info flex items-center justify-center">
            <Clock className="w-5 h-5" />
          </div>
        </div>

        <div className="rounded-2xl border border-line bg-container p-4 flex items-center justify-between">
          <div>
            <div className="text-caption text-fg-muted">Doanh thu đơn hoàn tất</div>
            <div className="mt-1 text-section font-extrabold mono text-accent-strong">
              {formatCurrencyVnd(metrics.completedRevenue)}
            </div>
          </div>
          <div className="w-10 h-10 rounded-xl bg-accent-tint text-accent-strong flex items-center justify-center">
            <CheckCircle2 className="w-5 h-5" />
          </div>
        </div>

        <div className="rounded-2xl border border-line bg-container p-4 flex items-center justify-between">
          <div>
            <div className="text-caption text-fg-muted">Đơn chờ hoàn tiền</div>
            <div className="mt-1 text-kpi mono text-warning">
              {metrics.refundPendingCount}
            </div>
          </div>
          <div className="w-10 h-10 rounded-xl bg-warning-tint text-warning flex items-center justify-center">
            <RotateCcw className="w-5 h-5" />
          </div>
        </div>
      </div>

      <OrderFilterBar
        stores={stores}
        storeFilter={storeFilter}
        onStoreFilterChange={setStoreFilter}
        channelFilter={channelFilter}
        onChannelFilterChange={setChannelFilter}
        statusFilter={statusFilter}
        onStatusFilterChange={setStatusFilter}
        paymentFilter={paymentFilter}
        onPaymentFilterChange={setPaymentFilter}
        keyword={keyword}
        onKeywordChange={setKeyword}
        onRefresh={loadOrders}
      />

      {loadError ? (
        <ErrorState message={loadError} onRetry={loadOrders} />
      ) : (
        <ManagedOrdersTable
          orders={orders}
          isLoading={isLoading}
          showStoreColumn={true}
          onSelectOrder={openOrderDetail}
        />
      )}

      <OrderFulfillmentModal
        order={selectedOrder}
        isAdminMode={true}
        serialInputs={serialInputs}
        onSerialInputChange={(itemId, val) =>
          setSerialInputs((prev) => ({ ...prev, [itemId]: val }))
        }
        suggestedSerials={suggestedSerials}
        onLoadSuggestions={loadSerialSuggestions}
        onAssignSerial={assignSerial}
        onRemoveSerial={removeSerial}
        onTransitionStatus={transitionStatus}
        onPushTo3pl={pushTo3pl}
        onOpenReturnModal={() => setReturnModalOpen(true)}
        onConfirmBankTransfer={(txId) => confirmBankTransfer(txId)}
        onConfirmInStoreCashPayment={confirmInStoreCashPayment}
        onOrderUpdated={syncSelectedOrderFromLive}
        onOpenRefundModal={() => setRefundModalOpen(true)}
        isBusy={actionBusy}
        error={actionError}
        onClose={closeOrderDetail}
      />

      <ReturnRestockModal
        isOpen={returnModalOpen}
        order={selectedOrder}
        isBusy={actionBusy}
        error={actionError}
        onClose={() => setReturnModalOpen(false)}
        onConfirm={confirmReturnRestock}
      />

      <ProcessRefundModal
        isOpen={refundModalOpen}
        order={selectedOrder}
        isBusy={actionBusy}
        error={actionError}
        onClose={() => setRefundModalOpen(false)}
        onConfirm={processRefund}
      />
    </div>
  );
};
