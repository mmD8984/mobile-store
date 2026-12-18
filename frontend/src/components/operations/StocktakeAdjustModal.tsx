import React, { useEffect, useState } from 'react';
import { AlertCircle } from 'lucide-react';
import { StoreInventory } from '@/types/models';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { Input, Textarea } from '@/components/ui/Input';

interface StocktakeAdjustModalProps {
  row: StoreInventory | null;
  isBusy: boolean;
  error: string | null;
  onClose: () => void;
  onSubmit: (payload: {
    newQuantity: number;
    reason: string;
    addedImeisText?: string;
    removedImeisText?: string;
  }) => Promise<boolean>;
}

export const StocktakeAdjustModal: React.FC<StocktakeAdjustModalProps> = ({
  row,
  isBusy,
  error,
  onClose,
  onSubmit,
}) => {
  const [newQty, setNewQty] = useState<number>(0);
  const [reason, setReason] = useState('Kiểm kê thực tế định kỳ tại cửa hàng');
  const [addedImeis, setAddedImeis] = useState('');
  const [removedImeis, setRemovedImeis] = useState('');

  useEffect(() => {
    if (row) {
      setNewQty(row.quantity);
      setAddedImeis('');
      setRemovedImeis('');
    }
  }, [row]);

  if (!row) return null;

  const delta = newQty - row.quantity;

  return (
    <Modal
      isOpen={Boolean(row)}
      onClose={onClose}
      title="Điều chỉnh kiểm kê tồn kho"
      subtitle={`${row.productName ? `${row.productName} — ` : ''}${row.skuName} • ${row.storeName}`}
      size="md"
      footer={
        <>
          <Button variant="outline" onClick={onClose} disabled={isBusy}>
            Hủy
          </Button>
          <Button
            variant="primary"
            isLoading={isBusy}
            onClick={() =>
              onSubmit({
                newQuantity: newQty,
                reason,
                addedImeisText: addedImeis,
                removedImeisText: removedImeis,
              })
            }
          >
            Lưu kết quả kiểm kê
          </Button>
        </>
      }
    >
      <div className="space-y-3.5">
        <div className="p-3.5 rounded-2xl bg-muted/50 border border-line grid grid-cols-3 gap-2 text-center">
          <div>
            <div className="text-[11px] text-fg-subtle">Tồn trên sổ</div>
            <div className="mono font-bold text-meta text-fg">{row.quantity}</div>
          </div>
          <div>
            <div className="text-[11px] text-fg-subtle">Đang giữ đơn</div>
            <div className="mono font-bold text-meta text-warning">
              {row.reservedQuantity}
            </div>
          </div>
          <div>
            <div className="text-[11px] text-fg-subtle">Chênh lệch</div>
            <div
              className={`mono font-bold text-meta ${
                delta > 0
                  ? 'text-success'
                  : delta < 0
                  ? 'text-danger'
                  : 'text-fg-muted'
              }`}
            >
              {delta > 0 ? `+${delta}` : delta}
            </div>
          </div>
        </div>

        <Input
          label="Số lượng thực tế kiểm đếm được"
          type="number"
          min={row.reservedQuantity}
          required
          value={newQty}
          onChange={(e) => setNewQty(Math.max(0, Number(e.target.value) || 0))}
          hint={`Tối thiểu từ ${row.reservedQuantity} (số lượng đang giữ cho đơn đặt hàng)`}
        />

        {row.requiresSerial && delta > 0 && (
          <Textarea
            label={`Danh sách ${delta} mã IMEI bổ sung vào kho (mỗi dòng 1 mã)`}
            required
            rows={3}
            value={addedImeis}
            onChange={(e) => setAddedImeis(e.target.value)}
            className="mono"
            placeholder="Nhập các mã IMEI 15 số..."
          />
        )}

        {row.requiresSerial && delta < 0 && (
          <Textarea
            label={`Danh sách ${Math.abs(delta)} mã IMEI xuất giảm khỏi kho (mỗi dòng 1 mã)`}
            required
            rows={3}
            value={removedImeis}
            onChange={(e) => setRemovedImeis(e.target.value)}
            className="mono"
            placeholder="Nhập các mã IMEI 15 số..."
          />
        )}

        <Textarea
          label="Lý do điều chỉnh kiểm kê"
          required
          rows={2}
          value={reason}
          onChange={(e) => setReason(e.target.value)}
        />

        {error && (
          <div className="p-3 rounded-2xl bg-danger-tint border border-danger/30 text-danger flex items-start gap-2">
            <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
            <span>{error}</span>
          </div>
        )}
      </div>
    </Modal>
  );
};
