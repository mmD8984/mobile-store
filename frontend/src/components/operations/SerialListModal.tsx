import React from 'react';
import { Loader2 } from 'lucide-react';
import { StoreInventory } from '@/types/models';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';

interface SerialListModalProps {
  row: StoreInventory | null;
  serials: string[];
  isLoading: boolean;
  onClose: () => void;
}

export const SerialListModal: React.FC<SerialListModalProps> = ({
  row,
  serials,
  isLoading,
  onClose,
}) => {
  if (!row) return null;

  return (
    <Modal
      isOpen={Boolean(row)}
      onClose={onClose}
      title="Danh sách mã IMEI sẵn có trong kho"
      subtitle={`${row.productName ? `${row.productName} — ` : ''}${row.skuName} • ${row.storeName}`}
      size="md"
      footer={
        <Button variant="primary" onClick={onClose}>
          Đóng
        </Button>
      }
    >
      {isLoading ? (
        <div className="py-8 flex items-center justify-center gap-2 text-fg-muted">
          <Loader2 className="w-4 h-4 animate-spin text-accent-strong" />
          <span>Đang tải danh sách IMEI...</span>
        </div>
      ) : serials.length === 0 ? (
        <div className="py-6 text-center text-fg-muted">
          Hiện không có mã IMEI nào ở trạng thái sẵn sàng bán tại kho này.
        </div>
      ) : (
        <div className="space-y-2.5">
          <div className="text-fg-muted">
            Tổng cộng <strong className="mono text-fg">{serials.length}</strong> thiết bị sẵn sàng bán:
          </div>
          <div className="grid grid-cols-2 gap-2 max-h-72 overflow-y-auto pr-1">
            {serials.map((imei) => (
              <div
                key={imei}
                className="mono px-3 py-2 rounded-xl border border-line bg-muted/40 font-semibold text-fg text-center"
              >
                {imei}
              </div>
            ))}
          </div>
        </div>
      )}
    </Modal>
  );
};
