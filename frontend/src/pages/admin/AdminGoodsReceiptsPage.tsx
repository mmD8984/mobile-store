import React, { useState } from 'react';
import { RefreshCw } from 'lucide-react';
import { useCatalogStore } from '@/store/useCatalogStore';
import { useGoodsReceipts } from '@/hooks/useGoodsReceipts';
import { GoodsReceiptFormCard } from '@/components/operations/GoodsReceiptFormCard';
import { GoodsReceiptsTable } from '@/components/operations/GoodsReceiptsTable';
import { GoodsReceiptDetailModal } from '@/components/operations/GoodsReceiptDetailModal';
import { SupplierFormModal } from '@/components/operations/SupplierFormModal';
import { Button } from '@/components/ui/Button';
import { ErrorState } from '@/components/ui/StateViews';

export const AdminGoodsReceiptsPage: React.FC = () => {
  const { stores, products } = useCatalogStore();

  const {
    allSkus,
    storeFilter,
    setStoreFilter,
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
    defaultStoreId: stores[0]?.id || 1,
  });

  const [supplierModalOpen, setSupplierModalOpen] = useState(false);

  return (
    <div className="space-y-6">
      <GoodsReceiptFormCard
        stores={stores}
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
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h3 className="m-0 text-section font-bold text-fg">
            Danh sách phiếu nhập kho ({receipts.length})
          </h3>

          <div className="flex items-center gap-2">
            <select
              aria-label="Lọc theo cửa hàng"
              value={storeFilter ?? ''}
              onChange={(e) =>
                setStoreFilter(
                  e.target.value ? Number(e.target.value) : undefined
                )
              }
              className="h-9 px-3 rounded-xl border border-line bg-container text-caption font-semibold text-fg outline-none cursor-pointer"
            >
              <option value="">Tất cả cửa hàng</option>
              {stores.map((s) => (
                <option key={s.id} value={s.id}>
                  {s.name}
                </option>
              ))}
            </select>

            <Button
              variant="outline"
              size="sm"
              onClick={loadData}
              leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
            >
              Làm mới
            </Button>
          </div>
        </div>

        {loadError ? (
          <ErrorState message={loadError} onRetry={loadData} />
        ) : (
          <GoodsReceiptsTable
            receipts={receipts}
            isLoading={isLoading}
            showStoreColumn={true}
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
