import React, { useState } from 'react';
import { useAuthStore } from '@/store/useAuthStore';
import { useCatalogStore } from '@/store/useCatalogStore';
import { useManagedOrders } from '@/hooks/useManagedOrders';
import { OrderFilterBar } from '@/components/operations/OrderFilterBar';
import { ManagedOrdersTable } from '@/components/operations/ManagedOrdersTable';
import { OrderFulfillmentModal } from '@/components/operations/OrderFulfillmentModal';
import { ReturnRestockModal } from '@/components/operations/ReturnRestockModal';
import { ErrorState } from '@/components/ui/StateViews';

export const StaffOrdersPage: React.FC = () => {
  const user = useAuthStore((s) => s.user);
  const stores = useCatalogStore((s) => s.stores);
  const lockedStoreId = user?.storeId || 1;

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
    confirmInStoreCashPayment,
    syncSelectedOrderFromLive,
    pushTo3pl,
  } = useManagedOrders({ lockedStoreId });

  const [returnModalOpen, setReturnModalOpen] = useState(false);

  return (
    <div className="space-y-4">
      <OrderFilterBar
        stores={stores}
        lockedStoreId={lockedStoreId}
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
          showStoreColumn={false}
          onSelectOrder={openOrderDetail}
        />
      )}

      <OrderFulfillmentModal
        order={selectedOrder}
        isAdminMode={false}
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
        onConfirmInStoreCashPayment={confirmInStoreCashPayment}
        onOrderUpdated={syncSelectedOrderFromLive}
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
    </div>
  );
};
