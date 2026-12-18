import React, { useState } from 'react';
import { useAuthStore } from '@/store/useAuthStore';
import { useCatalogStore } from '@/store/useCatalogStore';
import { useGoodsReceipts } from '@/hooks/useGoodsReceipts';
import { GoodsReceiptFormCard } from '@/components/operations/GoodsReceiptFormCard';
import { GoodsReceiptsTable } from '@/components/operations/GoodsReceiptsTable';
import { GoodsReceiptDetailModal } from '@/components/operations/GoodsReceiptDetailModal';
import { SupplierFormModal } from '@/components/operations/SupplierFormModal';
import { ErrorState } from '@/components/ui/StateViews';

export const StaffGoodsReceiptsPage: React.FC = () => {
  const user = useAuthStore((s) => s.user);
  const { stores, products } = useCatalogStore();
  const lockedStoreId = user?.storeId || 1;

  const {
    allSkus,
    receiptStoreId,
    setReceiptStoreId,
    suppliers,
    receipts,
    isLoading,
    loadError,
    loadData,
    supplierId,
    setSupplierId,
    receiptNote,
    setReceiptNote,
    draftLines,
    addDraftLine,
    removeDraftLine,
    updateDraftLine,
    scanImeiIntoLine,
    removeImeiFromLine,
    excelReport,
    downloadTemplate,
    uploadImeiFile,
    createSupplier,
    submitBusy,
    formError,
    submitReceipt,
    selectedReceipt,
    setSelectedReceipt,
  } = useGoodsReceipts({
    products,
    lockedStoreId,
  });

  const [supplierModalOpen, setSupplierModalOpen] = useState(false);

  return (
    <div className="space-y-6">
      <GoodsReceiptFormCard
        stores={stores}
        lockedStoreId={lockedStoreId}
        receiptStoreId={receiptStoreId}
        onReceiptStoreChange={setReceiptStoreId}
        suppliers={suppliers}
        supplierId={supplierId}
        onSupplierChange={setSupplierId}
        onOpenNewSupplierModal={() => setSupplierModalOpen(true)}
        allSkus={allSkus}
        draftLines={draftLines}
        onAddDraftLine={addDraftLine}
        onRemoveDraftLine={removeDraftLine}
        onUpdateDraftLine={updateDraftLine}
        onScanImei={scanImeiIntoLine}
        onRemoveImei={removeImeiFromLine}
        excelReport={excelReport}
        onDownloadTemplate={downloadTemplate}
        onUploadFile={uploadImeiFile}
        receiptNote={receiptNote}
        onReceiptNoteChange={setReceiptNote}
        isSubmitting={submitBusy}
        error={formError}
        onSubmit={submitReceipt}
      />

      <div className="space-y-3">
        <h3 className="m-0 text-section font-bold text-fg">
          Lịch sử phiếu nhập kho tại cửa hàng ({receipts.length})
        </h3>
        {loadError ? (
          <ErrorState message={loadError} onRetry={loadData} />
        ) : (
          <GoodsReceiptsTable
            receipts={receipts}
            isLoading={isLoading}
            showStoreColumn={false}
            onSelectReceipt={setSelectedReceipt}
          />
        )}
      </div>

      <SupplierFormModal
        isOpen={supplierModalOpen}
        onClose={() => setSupplierModalOpen(false)}
        onSubmit={createSupplier}
      />

      <GoodsReceiptDetailModal
        receipt={selectedReceipt}
        onClose={() => setSelectedReceipt(null)}
      />
    </div>
  );
};
