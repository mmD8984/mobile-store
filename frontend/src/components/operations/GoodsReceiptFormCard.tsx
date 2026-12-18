import React, { useRef, useState } from 'react';
import {
  AlertCircle,
  Barcode,
  Download,
  Plus,
  Trash2,
  Upload,
} from 'lucide-react';
import { Store } from '@/types/models';
import {
  ExcelImeiParseResult,
  SupplierItem,
} from '@/services/posAndInventoryService';
import { CatalogSkuOption, DraftReceiptLine } from '@/hooks/useGoodsReceipts';
import { Button } from '@/components/ui/Button';
import { Input, Select, Textarea } from '@/components/ui/Input';
import { formatCurrencyVnd } from '@/utils/formatters';

interface GoodsReceiptFormCardProps {
  stores: Store[];
  lockedStoreId?: number;
  receiptStoreId: number;
  onReceiptStoreChange: (storeId: number) => void;
  suppliers: SupplierItem[];
  supplierId: number;
  onSupplierChange: (supplierId: number) => void;
  onOpenNewSupplierModal: () => void;
  allSkus: CatalogSkuOption[];
  draftLines: DraftReceiptLine[];
  onAddDraftLine: (skuId: number) => void;
  onRemoveDraftLine: (skuId: number) => void;
  onUpdateDraftLine: (skuId: number, patch: Partial<DraftReceiptLine>) => void;
  onScanImei: (skuId: number) => void;
  onRemoveImei: (skuId: number, imei: string) => void;
  excelReport: ExcelImeiParseResult | null;
  onDownloadTemplate: () => void;
  onUploadFile: (file: File) => void;
  receiptNote: string;
  onReceiptNoteChange: (val: string) => void;
  isSubmitting: boolean;
  error: string | null;
  onSubmit: () => void;
}

export const GoodsReceiptFormCard: React.FC<GoodsReceiptFormCardProps> = ({
  stores,
  lockedStoreId,
  receiptStoreId,
  onReceiptStoreChange,
  suppliers,
  supplierId,
  onSupplierChange,
  onOpenNewSupplierModal,
  allSkus,
  draftLines,
  onAddDraftLine,
  onRemoveDraftLine,
  onUpdateDraftLine,
  onScanImei,
  onRemoveImei,
  excelReport,
  onDownloadTemplate,
  onUploadFile,
  receiptNote,
  onReceiptNoteChange,
  isSubmitting,
  error,
  onSubmit,
}) => {
  const [pickedSkuId, setPickedSkuId] = useState<number>(allSkus[0]?.skuId || 0);
  const fileInputRef = useRef<HTMLInputElement>(null);

  const totalCost = draftLines.reduce(
    (sum, l) => sum + l.quantity * l.unitCost,
    0
  );

  return (
    <div className="rounded-3xl border border-line bg-container p-5 sm:p-6 space-y-5 shadow-sm">
      <div className="flex flex-wrap items-center justify-between gap-3 pb-3.5 border-b border-line">
        <div>
          <h2 className="m-0 text-section font-bold text-fg">
            Lập phiếu nhập hàng vào kho
          </h2>
          <p className="m-0 text-caption text-fg-muted mt-0.5">
            Chọn nhà cung cấp, thêm sản phẩm và quét mã IMEI hoặc tải lên danh sách từ tệp Excel
          </p>
        </div>

        <div className="flex items-center gap-2 flex-wrap">
          <Button
            variant="outline"
            size="sm"
            onClick={onDownloadTemplate}
            leftIcon={<Download className="w-3.5 h-3.5" />}
          >
            Tải tệp mẫu Excel
          </Button>
          <input
            ref={fileInputRef}
            type="file"
            accept=".xlsx,.xls,.csv"
            className="hidden"
            onChange={(e) => {
              const file = e.target.files?.[0];
              e.target.value = '';
              if (file) onUploadFile(file);
            }}
          />
          <Button
            variant="secondary"
            size="sm"
            onClick={() => fileInputRef.current?.click()}
            leftIcon={<Upload className="w-3.5 h-3.5" />}
          >
            Nhập IMEI từ Excel
          </Button>
        </div>
      </div>

      {error && (
        <div className="p-3.5 rounded-2xl bg-danger-tint border border-danger/30 text-danger text-caption flex items-start gap-2">
          <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
          <span>{error}</span>
        </div>
      )}

      {excelReport && (
        <div className="p-3.5 rounded-2xl bg-accent-tint/60 border border-accent-strong/30 text-caption space-y-1">
          <div className="font-bold text-fg">
            Kết quả đọc tệp Excel: {excelReport.validImeis.length} mã IMEI hợp lệ /{' '}
            {excelReport.totalRowsRead} dòng dữ liệu
          </div>
          {excelReport.invalidEntries.length > 0 && (
            <div className="text-danger text-[11.5px]">
              Bỏ qua {excelReport.invalidEntries.length} dòng chưa hợp lệ:{' '}
              {excelReport.invalidEntries
                .slice(0, 3)
                .map((x) => `${x.imei} (${x.reason})`)
                .join('; ')}
            </div>
          )}
        </div>
      )}

      {/* Store & Supplier */}
      <div className="grid grid-cols-1 md:grid-cols-12 gap-3.5 items-end">
        {lockedStoreId === undefined && (
          <div className="md:col-span-4">
            <Select
              label="Kho cửa hàng nhận hàng"
              value={receiptStoreId}
              onChange={(e) => onReceiptStoreChange(Number(e.target.value))}
            >
              {stores.map((s) => (
                <option key={s.id} value={s.id}>
                  {s.name}
                </option>
              ))}
            </Select>
          </div>
        )}

        <div className={lockedStoreId === undefined ? 'md:col-span-6' : 'md:col-span-9'}>
          <Select
            label="Nhà cung cấp"
            value={supplierId}
            onChange={(e) => onSupplierChange(Number(e.target.value))}
          >
            {suppliers.map((sup) => (
              <option key={sup.id} value={sup.id}>
                {sup.name} ({sup.code})
              </option>
            ))}
          </Select>
        </div>

        <div className="md:col-span-2">
          <Button
            variant="outline"
            fullWidth
            onClick={onOpenNewSupplierModal}
            leftIcon={<Plus className="w-4 h-4" />}
          >
            Thêm NCC
          </Button>
        </div>
      </div>

      {/* Add SKU Line */}
      <div className="p-3.5 rounded-2xl bg-muted/40 border border-line flex flex-col sm:flex-row items-stretch sm:items-center gap-2.5">
        <select
          aria-label="Chọn sản phẩm thêm vào phiếu nhập"
          value={pickedSkuId || allSkus[0]?.skuId || ''}
          onChange={(e) => setPickedSkuId(Number(e.target.value))}
          className="flex-1 h-10 px-3.5 rounded-xl border border-line bg-container text-caption font-medium text-fg outline-none"
        >
          {allSkus.map((sku) => (
            <option key={sku.skuId} value={sku.skuId}>
              {sku.label}
            </option>
          ))}
        </select>
        <Button
          variant="primary"
          onClick={() => onAddDraftLine(pickedSkuId || allSkus[0]?.skuId)}
          leftIcon={<Plus className="w-4 h-4" />}
        >
          Thêm sản phẩm
        </Button>
      </div>

      {/* Draft Lines */}
      {draftLines.length > 0 && (
        <div className="space-y-3">
          {draftLines.map((line) => (
            <div
              key={line.skuId}
              className="p-4 rounded-2xl border border-line bg-muted/20 space-y-3"
            >
              <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                <div>
                  <div className="font-bold text-meta text-fg">{line.label}</div>
                  <div className="text-[11.5px] text-fg-muted">
                    {line.requiresSerial
                      ? 'Sản phẩm quản lý theo mã IMEI 15 số'
                      : 'Sản phẩm nhập theo số lượng'}
                  </div>
                </div>
                <button
                  type="button"
                  onClick={() => onRemoveDraftLine(line.skuId)}
                  className="self-end sm:self-center w-8 h-8 rounded-xl hover:bg-danger-tint text-fg-muted hover:text-danger flex items-center justify-center cursor-pointer"
                >
                  <Trash2 className="w-4 h-4" />
                </button>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                <Input
                  label="Số lượng nhập"
                  type="number"
                  min={Math.max(1, line.imeis.length)}
                  value={line.quantity}
                  onChange={(e) =>
                    onUpdateDraftLine(line.skuId, {
                      quantity: Math.max(1, Number(e.target.value) || 1),
                    })
                  }
                />
                <Input
                  label="Đơn giá nhập (₫)"
                  type="number"
                  min={0}
                  step={50000}
                  value={line.unitCost}
                  onChange={(e) =>
                    onUpdateDraftLine(line.skuId, {
                      unitCost: Math.max(0, Number(e.target.value) || 0),
                    })
                  }
                />
                <div className="space-y-1.5">
                  <span className="block text-caption font-semibold text-fg">
                    Thành tiền dòng
                  </span>
                  <div className="h-10 px-3.5 rounded-xl border border-line bg-muted/40 flex items-center mono font-bold text-fg">
                    {formatCurrencyVnd(line.quantity * line.unitCost)}
                  </div>
                </div>
              </div>

              {line.requiresSerial && (
                <div className="p-3 rounded-2xl bg-container border border-line space-y-2.5">
                  <div className="flex items-center justify-between text-caption">
                    <span className="inline-flex items-center gap-1.5 font-semibold text-fg">
                      <Barcode className="w-4 h-4 text-accent-strong" />
                      <span>
                        Danh sách IMEI nhập kho ({line.imeis.length}/{line.quantity})
                      </span>
                    </span>
                  </div>

                  <div className="flex items-center gap-2">
                    <input
                      type="text"
                      inputMode="numeric"
                      maxLength={15}
                      value={line.scanInput}
                      onChange={(e) =>
                        onUpdateDraftLine(line.skuId, {
                          scanInput: e.target.value.replace(/\D/g, ''),
                        })
                      }
                      onKeyDown={(e) => {
                        if (e.key === 'Enter') {
                          e.preventDefault();
                          onScanImei(line.skuId);
                        }
                      }}
                      placeholder="Quét mã vạch hoặc nhập 15 chữ số IMEI..."
                      className="flex-1 h-9 px-3 rounded-xl border border-line bg-muted/40 focus:bg-container mono text-caption text-fg outline-none"
                    />
                    <Button
                      variant="secondary"
                      size="sm"
                      onClick={() => onScanImei(line.skuId)}
                    >
                      Thêm mã
                    </Button>
                  </div>

                  {line.imeis.length > 0 && (
                    <div className="flex flex-wrap gap-1.5 pt-1">
                      {line.imeis.map((imei) => (
                        <span
                          key={imei}
                          className="inline-flex items-center gap-1.5 mono text-[11px] px-2.5 py-1 rounded-lg bg-muted border border-line font-semibold text-fg"
                        >
                          <span>{imei}</span>
                          <button
                            type="button"
                            onClick={() => onRemoveImei(line.skuId, imei)}
                            className="text-fg-subtle hover:text-danger cursor-pointer"
                          >
                            ×
                          </button>
                        </span>
                      ))}
                    </div>
                  )}
                </div>
              )}
            </div>
          ))}
        </div>
      )}

      <Textarea
        label="Ghi chú phiếu nhập (không bắt buộc)"
        rows={2}
        value={receiptNote}
        onChange={(e) => onReceiptNoteChange(e.target.value)}
        placeholder="Số hóa đơn VAT nhà cung cấp, ghi chú lô hàng..."
      />

      <div className="pt-3 border-t border-line flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div className="text-caption">
          Tổng giá trị phiếu nhập:{' '}
          <strong className="mono text-title text-danger ml-1">
            {formatCurrencyVnd(totalCost)}
          </strong>
        </div>

        <Button
          variant="primary"
          size="lg"
          isLoading={isSubmitting}
          disabled={draftLines.length === 0}
          onClick={onSubmit}
        >
          Hoàn tất nhập kho
        </Button>
      </div>
    </div>
  );
};
