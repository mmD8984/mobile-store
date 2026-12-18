import React, { useEffect, useState } from 'react';
import { AlertCircle } from 'lucide-react';
import { Order } from '@/types/models';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { Input, Select, Textarea } from '@/components/ui/Input';
import { formatCurrencyVnd } from '@/utils/formatters';

interface ProcessRefundModalProps {
  isOpen: boolean;
  order: Order | null;
  isBusy: boolean;
  error: string | null;
  onClose: () => void;
  onConfirm: (payload: {
    refundType: 'REFUNDED' | 'PARTIALLY_REFUNDED';
    refundAmount?: number;
    bankReferenceCode?: string;
    note: string;
  }) => Promise<boolean>;
}

export const ProcessRefundModal: React.FC<ProcessRefundModalProps> = ({
  isOpen,
  order,
  isBusy,
  error,
  onClose,
  onConfirm,
}) => {
  const [refundType, setRefundType] = useState<'REFUNDED' | 'PARTIALLY_REFUNDED'>(
    'REFUNDED'
  );
  const [refundAmount, setRefundAmount] = useState<number>(0);
  const [bankRef, setBankRef] = useState('');
  const [note, setNote] = useState('Hoàn tiền chuyển khoản cho khách hàng');

  useEffect(() => {
    if (order && isOpen) {
      setRefundType('REFUNDED');
      setRefundAmount(order.totalAmount);
      setBankRef('');
    }
  }, [order, isOpen]);

  if (!order) return null;

  const handleSubmit = async () => {
    const ok = await onConfirm({
      refundType,
      refundAmount:
        refundType === 'PARTIALLY_REFUNDED' ? refundAmount : order.totalAmount,
      bankReferenceCode: bankRef.trim() || undefined,
      note: note.trim(),
    });
    if (ok) onClose();
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title={`Hoàn tiền đơn hàng ${order.orderCode}`}
      subtitle={`Giá trị đơn hàng: ${formatCurrencyVnd(order.totalAmount)}`}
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
            Xác nhận hoàn tiền
          </Button>
        </>
      }
    >
      <div className="space-y-3.5">
        <Select
          label="Hình thức hoàn tiền"
          value={refundType}
          onChange={(e) =>
            setRefundType(e.target.value as 'REFUNDED' | 'PARTIALLY_REFUNDED')
          }
        >
          <option value="REFUNDED">Hoàn tiền toàn bộ</option>
          <option value="PARTIALLY_REFUNDED">Hoàn tiền một phần</option>
        </Select>

        {refundType === 'PARTIALLY_REFUNDED' && (
          <Input
            label="Số tiền hoàn trả (₫)"
            type="number"
            min={1000}
            max={order.totalAmount}
            value={refundAmount}
            onChange={(e) => setRefundAmount(Number(e.target.value) || 0)}
          />
        )}

        <Input
          label="Mã giao dịch ngân hàng"
          value={bankRef}
          onChange={(e) => setBankRef(e.target.value)}
          placeholder="Nhập mã bút toán chuyển khoản hoàn tiền..."
        />

        <Textarea
          label="Ghi chú hoàn tiền"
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
