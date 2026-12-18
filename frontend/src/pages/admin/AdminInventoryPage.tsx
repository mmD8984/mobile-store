import React from 'react';
import { useCatalogStore } from '@/store/useCatalogStore';
import { useInventoryData } from '@/hooks/useInventoryData';
import { InventoryFilterBar } from '@/components/operations/InventoryFilterBar';
import { InventoryTable } from '@/components/operations/InventoryTable';
import { SerialListModal } from '@/components/operations/SerialListModal';
import { InventoryHistoryModal } from '@/components/operations/InventoryHistoryModal';
import { StocktakeAdjustModal } from '@/components/operations/StocktakeAdjustModal';
import { ErrorState } from '@/components/ui/StateViews';

export const AdminInventoryPage: React.FC = () => {
  const stores = useCatalogStore((s) => s.stores);

  const {
    storeFilter,
    setStoreFilter,
    productTypeFilter,
    onProductTypeFilterChange,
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
    setProductTypeFilter,
  } = useInventoryData() as ReturnType<typeof useInventoryData> & {
    onProductTypeFilterChange?: (t: string) => void;
  };

  return (
    <div className="space-y-4">
      <InventoryFilterBar
        stores={stores}
        storeFilter={storeFilter}
        onStoreFilterChange={setStoreFilter}
        productTypeFilter={productTypeFilter}
        onProductTypeFilterChange={
          onProductTypeFilterChange || setProductTypeFilter
        }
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
          showStoreColumn={true}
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
