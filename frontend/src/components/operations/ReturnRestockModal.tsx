import React, { useEffect, useState } from 'react';
import { AlertCircle } from 'lucide-react';
import { Order } from '@/types/models';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { Textarea } from '@/components/ui/Input';

interface ReturnRestockModalProps {
  isOpen: boolean;
  order: Order | null;
  isBusy: boolean;
  error: string | null;
  onClose: () => void;
  onConfirm: (scannedImeis: string[], note: string) => Promise<boolean>;
}

export const ReturnRestockModal: React.FC<ReturnRestockModalProps> = ({
  isOpen,
  order,
  isBusy,
  error,
  onClose,
  onConfirm,
}) => {
  const [imeisText, setImeisText] = useState('');
  const [note, setNote] = useState(
    'Nhân viên giao hàng bàn giao đủ sản phẩm hoàn về kho cửa hàng'
  );

  useEffect(() => {
    if (!order || !isOpen) return;
    const assigned = order.items.flatMap((i) => i.assignedImeis || []);
    setImeisText(assigned.join('\n'));
  }, [order, isOpen]);

  if (!order) return null;

  const expectedImeis = order.items.flatMap((i) => i.assignedImeis || []);

  const handleSubmit = async () => {
    const parsed = imeisText
      .split(/[\s,;]+/)
      .map((s) => s.trim())
      .filter(Boolean);
    const ok = await onConfirm(parsed, note);
    if (ok) onClose();
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title={`Nhận lại hàng giao chưa thành công — ${order.orderCode}`}
      subtitle="Kiểm tra và quét lại đúng các mã IMEI đã xuất để nhập hoàn về kho"
      size="md"
      footer={
        <>
          <Button variant="outline" onClick={onClose} disabled={isBusy}>
            Hủy
          </Button>
          <Button
            variant="primary"
            isLoading={isBusy}
            onClick={handleSubmit}
          >
            Xác nhận nhập lại kho
          </Button>
        </>
      }
    >
      <div className="space-y-3.5">
        {expectedImeis.length > 0 && (
          <div className="p-3 rounded-2xl bg-muted/50 border border-line space-y-1">
            <div className="text-[11.5px] font-semibold text-fg">
              Mã IMEI đã xuất trên đơn ({expectedImeis.length} máy):
            </div>
            <div className="mono text-caption text-accent-strong break-all">
              {expectedImeis.join(', ')}
            </div>
          </div>
        )}

        {expectedImeis.length > 0 && (
          <Textarea
            label="Danh sách IMEI quét nhận lại (mỗi dòng 1 mã)"
            required
            rows={3}
            value={imeisText}
            onChange={(e) => setImeisText(e.target.value)}
            className="mono"
          />
        )}

        <Textarea
          label="Ghi chú bàn giao"
          required
          rows={2}
          value={note}
          onChange={(e) => setNote(e.target.value)}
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
