import React from 'react';
import { Barcode, History, Sliders } from 'lucide-react';
import { StoreInventory } from '@/types/models';
import { DataColumn, DataTable } from '@/components/ui/DataTable';
import { StockAlertBadge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { getProductTypeLabel } from '@/utils/formatters';

interface InventoryTableProps {
  stocks: StoreInventory[];
  isLoading: boolean;
  showStoreColumn?: boolean;
  onViewSerials: (row: StoreInventory) => void;
  onViewHistory: (row: StoreInventory) => void;
  onAdjustStocktake: (row: StoreInventory) => void;
}

export const InventoryTable: React.FC<InventoryTableProps> = ({
  stocks,
  isLoading,
  showStoreColumn = true,
  onViewSerials,
  onViewHistory,
  onAdjustStocktake,
}) => {
  const columns: DataColumn<StoreInventory>[] = [
    {
      key: 'product',
      header: 'Sản phẩm & Phiên bản',
      render: (row) => (
        <div>
          <div className="font-bold text-fg">
            {row.productName ? `${row.productName} — ${row.skuName}` : row.skuName}
          </div>
          <div className="text-[11.5px] text-fg-muted flex items-center gap-2 mt-0.5">
            <span className="mono">{row.skuCode}</span>
            <span>•</span>
            <span>{getProductTypeLabel(row.productType)}</span>
          </div>
        </div>
      ),
    },
    ...(showStoreColumn
      ? [
          {
            key: 'store',
            header: 'Cửa hàng',
            render: (row: StoreInventory) => (
              <span className="font-medium text-fg">{row.storeName}</span>
            ),
          },
        ]
      : []),
    {
      key: 'physical',
      header: 'Tồn thực tế',
      align: 'right',
      render: (row) => (
        <span className="mono font-bold text-fg">{row.quantity}</span>
      ),
    },
    {
      key: 'reserved',
      header: 'Đang giữ đơn',
      align: 'right',
      render: (row) => (
        <span className="mono font-semibold text-warning">
          {row.reservedQuantity}
        </span>
      ),
    },
    {
      key: 'available',
      header: 'Có thể bán',
      align: 'right',
      render: (row) => (
        <span className="mono font-extrabold text-accent-strong">
          {row.availableQuantity}
        </span>
      ),
    },
    {
      key: 'status',
      header: 'Tình trạng',
      render: (row) => (
        <StockAlertBadge
          level={
            row.stockAlertLevel ||
            (row.availableQuantity <= 0
              ? 'OUT_OF_STOCK'
              : row.availableQuantity <= row.lowStockThreshold
              ? 'LOW_STOCK'
              : 'IN_STOCK')
          }
        />
      ),
    },
    {
      key: 'actions',
      header: 'Thao tác',
      align: 'right',
      render: (row) => (
        <div className="inline-flex items-center justify-end gap-1.5">
          {row.requiresSerial && (
            <Button
              variant="ghost"
              size="sm"
              onClick={() => onViewSerials(row)}
              leftIcon={<Barcode className="w-3.5 h-3.5" />}
            >
              IMEI
            </Button>
          )}
          <Button
            variant="ghost"
            size="sm"
            onClick={() => onViewHistory(row)}
            leftIcon={<History className="w-3.5 h-3.5" />}
          >
            Lịch sử
          </Button>
          <Button
            variant="secondary"
            size="sm"
            onClick={() => onAdjustStocktake(row)}
            leftIcon={<Sliders className="w-3.5 h-3.5" />}
          >
            Kiểm kê
          </Button>
        </div>
      ),
    },
  ];

  return (
    <DataTable
      columns={columns}
      data={stocks}
      rowKey={(row) => row.id}
      isLoading={isLoading}
      loadingMessage="Đang tải dữ liệu tồn kho..."
      emptyMessage="Không tìm thấy mặt hàng tồn kho phù hợp."
    />
  );
};
