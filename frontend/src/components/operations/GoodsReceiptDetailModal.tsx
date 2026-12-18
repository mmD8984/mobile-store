import React from 'react';
import { Printer } from 'lucide-react';
import { GoodsReceiptRecord } from '@/services/posAndInventoryService';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { formatCurrencyVnd, formatDateTimeVi } from '@/utils/formatters';

interface GoodsReceiptDetailModalProps {
  receipt: GoodsReceiptRecord | null;
  onClose: () => void;
}

export const GoodsReceiptDetailModal: React.FC<
  GoodsReceiptDetailModalProps
> = ({ receipt, onClose }) => {
  if (!receipt) return null;

  return (
    <Modal
      isOpen={Boolean(receipt)}
      onClose={onClose}
      title={`Phiếu nhập kho ${receipt.receiptCode}`}
      subtitle={`${receipt.storeName} • Lập lúc ${formatDateTimeVi(receipt.createdAt)}`}
      size="lg"
      footer={
        <>
          <Button variant="outline" onClick={onClose}>
            Đóng
          </Button>
          <Button
            variant="primary"
            leftIcon={<Printer className="w-4 h-4" />}
            onClick={() => window.print()}
          >
            In phiếu nhập kho
          </Button>
        </>
      }
    >
      <div className="space-y-4">
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <div className="p-3.5 rounded-2xl border border-line bg-muted/30 space-y-1">
            <div className="text-[11px] font-bold uppercase text-fg-subtle">
              Nhà cung cấp
            </div>
            <div className="font-bold text-fg">{receipt.supplierName}</div>
            <div className="mono text-fg-muted">{receipt.supplierCode}</div>
          </div>

          <div className="p-3.5 rounded-2xl border border-line bg-muted/30 space-y-1">
            <div className="text-[11px] font-bold uppercase text-fg-subtle">
              Kho tiếp nhận & Người lập
            </div>
            <div className="font-bold text-fg">{receipt.storeName}</div>
            <div className="text-fg-muted">Người lập: {receipt.createdByName}</div>
          </div>
        </div>

        <div className="rounded-2xl border border-line overflow-hidden">
          <div className="divide-y divide-line">
            {receipt.items.map((item) => (
              <div key={item.id} className="p-3.5 space-y-2">
                <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                  <div>
                    <div className="font-bold text-fg">
                      {item.productName} — {item.skuName}
                    </div>
                    <div className="text-fg-muted">
                      SL: <strong className="mono text-fg">{item.quantity}</strong> x{' '}
                      <span className="mono">{formatCurrencyVnd(item.unitCost)}</span>
                    </div>
                  </div>
                  <div className="mono font-bold text-fg">
                    {formatCurrencyVnd(item.totalCost)}
                  </div>
                </div>

                {item.importedImeis && item.importedImeis.length > 0 && (
                  <div className="flex flex-wrap gap-1.5 pt-1">
                    {item.importedImeis.map((imei) => (
                      <span
                        key={imei}
                        className="mono text-[11px] px-2 py-0.5 rounded bg-muted border border-line text-fg"
                      >
                        {imei}
                      </span>
                    ))}
                  </div>
                )}
              </div>
            ))}
          </div>
        </div>

        {receipt.note && (
          <div className="p-3 rounded-2xl bg-muted/30 border border-line text-fg-muted">
            Ghi chú: <strong className="text-fg">{receipt.note}</strong>
          </div>
        )}

        <div className="pt-2 border-t border-line flex items-baseline justify-between">
          <span className="font-bold text-fg">
            Tổng cộng ({receipt.totalQuantity} sản phẩm)
          </span>
          <span className="mono text-title font-extrabold text-danger">
            {formatCurrencyVnd(receipt.totalCostAmount)}
          </span>
        </div>
      </div>
    </Modal>
  );
};
