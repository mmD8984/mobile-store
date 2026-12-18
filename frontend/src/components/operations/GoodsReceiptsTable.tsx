import React from 'react';
import { Printer } from 'lucide-react';
import { GoodsReceiptRecord } from '@/services/posAndInventoryService';
import { DataColumn, DataTable } from '@/components/ui/DataTable';
import { Button } from '@/components/ui/Button';
import { formatCurrencyVnd, formatDateTimeVi } from '@/utils/formatters';

interface GoodsReceiptsTableProps {
  receipts: GoodsReceiptRecord[];
  isLoading: boolean;
  showStoreColumn?: boolean;
  onSelectReceipt: (receipt: GoodsReceiptRecord) => void;
}

export const GoodsReceiptsTable: React.FC<GoodsReceiptsTableProps> = ({
  receipts,
  isLoading,
  showStoreColumn = true,
  onSelectReceipt,
}) => {
  const columns: DataColumn<GoodsReceiptRecord>[] = [
    {
      key: 'code',
      header: 'Mã phiếu nhập',
      render: (row) => (
        <div>
          <div className="mono font-bold text-fg">{row.receiptCode}</div>
          <div className="text-[11px] text-fg-subtle">
            {formatDateTimeVi(row.createdAt)}
          </div>
        </div>
      ),
    },
    {
      key: 'supplier',
      header: 'Nhà cung cấp',
      render: (row) => (
        <div>
          <div className="font-semibold text-fg">{row.supplierName}</div>
          <div className="mono text-[11px] text-fg-muted">{row.supplierCode}</div>
        </div>
      ),
    },
    ...(showStoreColumn
      ? [
          {
            key: 'store',
            header: 'Cửa hàng nhập',
            render: (row: GoodsReceiptRecord) => (
              <span className="font-medium text-fg">{row.storeName}</span>
            ),
          },
        ]
      : []),
    {
      key: 'creator',
      header: 'Người lập',
      render: (row) => <span className="text-fg-muted">{row.createdByName}</span>,
    },
    {
      key: 'qty',
      header: 'Tổng số lượng',
      align: 'right',
      render: (row) => (
        <span className="mono font-bold text-fg">{row.totalQuantity}</span>
      ),
    },
    {
      key: 'cost',
      header: 'Tổng giá trị nhập',
      align: 'right',
      render: (row) => (
        <span className="mono font-bold text-danger">
          {formatCurrencyVnd(row.totalCostAmount)}
        </span>
      ),
    },
    {
      key: 'action',
      header: 'Thao tác',
      align: 'right',
      render: (row) => (
        <Button
          variant="secondary"
          size="sm"
          leftIcon={<Printer className="w-3.5 h-3.5" />}
          onClick={(e) => {
            e.stopPropagation();
            onSelectReceipt(row);
          }}
        >
          Xem phiếu
        </Button>
      ),
    },
  ];

  return (
    <DataTable
      columns={columns}
      data={receipts}
      rowKey={(row) => row.id}
      isLoading={isLoading}
      loadingMessage="Đang tải danh sách phiếu nhập kho..."
      emptyMessage="Chưa có phiếu nhập kho nào."
      onRowClick={onSelectReceipt}
    />
  );
};
