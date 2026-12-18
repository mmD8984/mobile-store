import React, { useState } from 'react';
import { AlertCircle } from 'lucide-react';
import { Order } from '@/types/models';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { Textarea } from '@/components/ui/Input';

interface CancelOrderModalProps {
  order: Order | null;
  isBusy: boolean;
  error: string | null;
  onClose: () => void;
  onConfirm: (reason: string) => void;
}

export const CancelOrderModal: React.FC<CancelOrderModalProps> = ({
  order,
  isBusy,
  error,
  onClose,
  onConfirm,
}) => {
  const [reason, setReason] = useState('Thay đổi nhu cầu mua hàng');

  if (!order) return null;

  const quickReasons = [
    'Thay đổi nhu cầu mua hàng',
    'Muốn đổi sang phiên bản hoặc màu sắc khác',
    'Cập nhật lại địa chỉ nhận hàng',
  ];

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    onConfirm(reason);
  };

  return (
    <Modal
      isOpen={Boolean(order)}
      onClose={onClose}
      title={`Hủy đơn hàng ${order.orderCode}`}
      subtitle="Vui lòng cho biết lý do để chúng tôi hỗ trợ bạn tốt hơn"
      size="md"
      footer={
        <>
          <Button variant="outline" onClick={onClose} disabled={isBusy}>
            Giữ lại đơn
          </Button>
          <Button
            variant="danger"
            isLoading={isBusy}
            onClick={() => onConfirm(reason)}
          >
            Xác nhận hủy đơn
          </Button>
        </>
      }
    >
      <form onSubmit={handleSubmit} className="space-y-3.5">
        <div className="flex flex-wrap gap-1.5">
          {quickReasons.map((r) => (
            <button
              key={r}
              type="button"
              onClick={() => setReason(r)}
              className={`px-2.5 py-1 rounded-lg border text-[11.5px] font-medium cursor-pointer ${
                reason === r
                  ? 'border-fg bg-accent-tint text-fg font-semibold'
                  : 'border-line bg-muted/40 text-fg-muted hover:text-fg'
              }`}
            >
              {r}
            </button>
          ))}
        </div>

        <Textarea
          label="Lý do hủy đơn"
          required
          rows={3}
          value={reason}
          onChange={(e) => setReason(e.target.value)}
          placeholder="Nhập lý do hủy đơn hàng..."
        />

        {order.paymentStatus === 'PAID' && (
          <div className="p-3 rounded-2xl bg-info-tint border border-info/30 text-info text-[12px]">
            Đơn hàng này đã thanh toán chuyển khoản. Sau khi hủy, bộ phận chăm sóc khách hàng sẽ tiến hành hoàn tiền lại vào tài khoản của bạn.
          </div>
        )}

        {error && (
          <div className="p-3 rounded-2xl bg-danger-tint border border-danger/30 text-danger flex items-start gap-2">
            <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
            <span>{error}</span>
          </div>
        )}
      </form>
    </Modal>
  );
};
