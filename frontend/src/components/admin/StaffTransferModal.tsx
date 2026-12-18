import React, { useEffect, useState } from 'react';
import { AlertCircle } from 'lucide-react';
import { Store } from '@/types/models';
import { StaffMember } from '@/services/adminService';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { Select, Textarea } from '@/components/ui/Input';

interface StaffTransferModalProps {
  staff: StaffMember | null;
  stores: Store[];
  isBusy: boolean;
  error: string | null;
  onClose: () => void;
  onConfirm: (toStoreId: number, reason: string) => Promise<boolean>;
}

export const StaffTransferModal: React.FC<StaffTransferModalProps> = ({
  staff,
  stores,
  isBusy,
  error,
  onClose,
  onConfirm,
}) => {
  const [toStoreId, setToStoreId] = useState<number>(0);
  const [reason, setReason] = useState(
    'Điều chuyển công tác giữa các cửa hàng trong chuỗi'
  );

  useEffect(() => {
    if (staff) {
      const otherStore =
        stores.find((s) => s.id !== staff.storeId) || stores[0];
      setToStoreId(otherStore?.id || 1);
    }
  }, [staff, stores]);

  if (!staff) return null;

  const handleSubmit = async () => {
    const ok = await onConfirm(toStoreId, reason.trim());
    if (ok) onClose();
  };

  return (
    <Modal
      isOpen={Boolean(staff)}
      onClose={onClose}
      title={`Điều chuyển cửa hàng — ${staff.fullName}`}
      subtitle={`Cửa hàng hiện tại: ${staff.storeName || 'Chưa phân công'}`}
      size="md"
      footer={
        <>
          <Button variant="outline" onClick={onClose} disabled={isBusy}>
            Hủy
          </Button>
          <Button
            variant="primary"
            isLoading={isBusy}
            disabled={!toStoreId || toStoreId === staff.storeId}
            onClick={handleSubmit}
          >
            Xác nhận điều chuyển
          </Button>
        </>
      }
    >
      <div className="space-y-3.5">
        {error && (
          <div className="p-3 rounded-2xl bg-danger-tint border border-danger/30 text-danger flex items-start gap-2">
            <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
            <span>{error}</span>
          </div>
        )}

        <Select
          label="Cửa hàng tiếp nhận"
          value={toStoreId}
          onChange={(e) => setToStoreId(Number(e.target.value))}
        >
          {stores.map((s) => (
            <option key={s.id} value={s.id} disabled={s.id === staff.storeId}>
              {s.name} {s.id === staff.storeId ? '(Hiện tại)' : ''}
            </option>
          ))}
        </Select>

        <Textarea
          label="Lý do điều chuyển"
          required
          rows={2}
          value={reason}
          onChange={(e) => setReason(e.target.value)}
        />
      </div>
    </Modal>
  );
};
