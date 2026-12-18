import React from 'react';
import { useAuthStore } from '@/store/useAuthStore';
import { useCatalogStore } from '@/store/useCatalogStore';
import { useInventoryData } from '@/hooks/useInventoryData';
import { InventoryFilterBar } from '@/components/operations/InventoryFilterBar';
import { InventoryTable } from '@/components/operations/InventoryTable';
import { SerialListModal } from '@/components/operations/SerialListModal';
import { InventoryHistoryModal } from '@/components/operations/InventoryHistoryModal';
import { StocktakeAdjustModal } from '@/components/operations/StocktakeAdjustModal';
import { ErrorState } from '@/components/ui/StateViews';

export const StaffInventoryPage: React.FC = () => {
  const user = useAuthStore((s) => s.user);
  const stores = useCatalogStore((s) => s.stores);
  const lockedStoreId = user?.storeId || 1;

  const {
    storeFilter,
    setStoreFilter,
    productTypeFilter,
    setProductTypeFilter,
    stockStatusFilter,
    setStockStatusFilter,
    keyword,
    setKeyword,
    stocks,
    isLoading,
    loadError,
    loadStocks,
    viewingSerialRow,
    rowSerials,
    loadingSerials,
    openSerialModal,
    closeSerialModal,
    transactions,
    loadingLedger,
    ledgerModalOpen,
    ledgerSkuFilter,
    openLedgerModal,
    closeLedgerModal,
    adjustingRow,
    adjustBusy,
    adjustError,
    openAdjustModal,
    closeAdjustModal,
    submitStocktake,
  } = useInventoryData({ lockedStoreId });

  return (
    <div className="space-y-4">
      <InventoryFilterBar
        stores={stores}
        lockedStoreId={lockedStoreId}
        storeFilter={storeFilter}
        onStoreFilterChange={setStoreFilter}
        productTypeFilter={productTypeFilter}
        onProductTypeFilterChange={setProductTypeFilter}
        stockStatusFilter={stockStatusFilter}
        onStockStatusFilterChange={setStockStatusFilter}
        keyword={keyword}
        onKeywordChange={setKeyword}
        onOpenGeneralLedger={() => openLedgerModal()}
        onRefresh={loadStocks}
      />

      {loadError ? (
        <ErrorState message={loadError} onRetry={loadStocks} />
      ) : (
        <InventoryTable
          stocks={stocks}
          isLoading={isLoading}
          showStoreColumn={false}
          onViewSerials={openSerialModal}
          onViewHistory={(row) => openLedgerModal(row)}
          onAdjustStocktake={openAdjustModal}
        />
      )}

      <SerialListModal
        row={viewingSerialRow}
        serials={rowSerials}
        isLoading={loadingSerials}
        onClose={closeSerialModal}
      />

      <InventoryHistoryModal
        isOpen={ledgerModalOpen}
        skuFilter={ledgerSkuFilter}
        transactions={transactions}
        isLoading={loadingLedger}
        onClose={closeLedgerModal}
      />

      <StocktakeAdjustModal
        row={adjustingRow}
        isBusy={adjustBusy}
        error={adjustError}
        onClose={closeAdjustModal}
        onSubmit={submitStocktake}
      />
    </div>
  );
};
