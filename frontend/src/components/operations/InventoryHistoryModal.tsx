import React from 'react';
import { StoreInventory } from '@/types/models';
import { InventoryTransactionRecord } from '@/services/posAndInventoryService';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { DataColumn, DataTable } from '@/components/ui/DataTable';
import { formatDateTimeVi, getInventoryTxTypeLabel } from '@/utils/formatters';

interface InventoryHistoryModalProps {
  isOpen: boolean;
  skuFilter: StoreInventory | null;
  transactions: InventoryTransactionRecord[];
  isLoading: boolean;
  onClose: () => void;
}

export const InventoryHistoryModal: React.FC<InventoryHistoryModalProps> = ({
  isOpen,
  skuFilter,
  transactions,
  isLoading,
  onClose,
}) => {
  const columns: DataColumn<InventoryTransactionRecord>[] = [
    {
      key: 'time',
      header: 'Thời gian',
      render: (tx) => (
        <span className="mono text-[11.5px] text-fg-muted">
          {formatDateTimeVi(tx.createdAt)}
        </span>
      ),
    },
    {
      key: 'product',
      header: 'Sản phẩm',
      render: (tx) => (
        <div>
          <div className="font-semibold text-fg">
            {tx.productName} — {tx.skuName}
          </div>
          <div className="text-[11px] text-fg-subtle">{tx.storeName}</div>
        </div>
      ),
    },
    {
      key: 'type',
      header: 'Nghiệp vụ',
      render: (tx) => (
        <div>
          <div className="font-semibold text-fg">
            {getInventoryTxTypeLabel(tx.transactionType)}
          </div>
          {tx.note && (
            <div className="text-[11.5px] text-fg-muted line-clamp-1">
              {tx.note}
            </div>
          )}
        </div>
      ),
    },
    {
      key: 'change',
      header: 'Thay đổi',
      align: 'right',
      render: (tx) => (
        <div className="mono font-bold">
          {tx.quantityChange !== 0 && (
            <div
              className={
                tx.quantityChange > 0 ? 'text-success' : 'text-danger'
              }
            >
              Tồn: {tx.quantityChange > 0 ? `+${tx.quantityChange}` : tx.quantityChange}
            </div>
          )}
          {tx.reservedChange !== 0 && (
            <div className="text-warning text-[11px]">
              Giữ đơn:{' '}
              {tx.reservedChange > 0 ? `+${tx.reservedChange}` : tx.reservedChange}
            </div>
          )}
        </div>
      ),
    },
    {
      key: 'after',
      header: 'Sau giao dịch',
      align: 'right',
      render: (tx) => (
        <div className="mono text-[11.5px]">
          <div>Tồn: <strong>{tx.quantityAfter}</strong></div>
          <div className="text-accent-strong">
            Bán được: <strong>{tx.availableAfter}</strong>
          </div>
        </div>
      ),
    },
    {
      key: 'performer',
      header: 'Người thực hiện',
      render: (tx) => (
        <span className="text-fg-muted">{tx.performedByName}</span>
      ),
    },
  ];

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title="Lịch sử biến động kho"
      subtitle={
        skuFilter
          ? `${skuFilter.productName ? `${skuFilter.productName} — ` : ''}${skuFilter.skuName} (${skuFilter.storeName})`
          : 'Toàn bộ giao dịch xuất nhập và giữ hàng gần đây'
      }
      size="xl"
      footer={
        <Button variant="primary" onClick={onClose}>
          Đóng
        </Button>
      }
    >
      <DataTable
        columns={columns}
        data={transactions}
        rowKey={(tx) => tx.id}
        isLoading={isLoading}
        loadingMessage="Đang tải lịch sử giao dịch kho..."
        emptyMessage="Chưa có biến động kho nào được ghi nhận."
      />
    </Modal>
  );
};
