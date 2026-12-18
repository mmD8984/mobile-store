import React from 'react';
import { History, RefreshCw, Search, Store as StoreIcon } from 'lucide-react';
import { Store } from '@/types/models';
import { Button } from '@/components/ui/Button';

interface InventoryFilterBarProps {
  stores: Store[];
  lockedStoreId?: number;
  storeFilter?: number;
  onStoreFilterChange: (storeId?: number) => void;
  productTypeFilter: string;
  onProductTypeFilterChange: (type: string) => void;
  stockStatusFilter: string;
  onStockStatusFilterChange: (status: string) => void;
  keyword: string;
  onKeywordChange: (val: string) => void;
  onOpenGeneralLedger: () => void;
  onRefresh: () => void;
}

export const InventoryFilterBar: React.FC<InventoryFilterBarProps> = ({
  stores,
  lockedStoreId,
  storeFilter,
  onStoreFilterChange,
  productTypeFilter,
  onProductTypeFilterChange,
  stockStatusFilter,
  onStockStatusFilterChange,
  keyword,
  onKeywordChange,
  onOpenGeneralLedger,
  onRefresh,
}) => {
  const lockedName =
    lockedStoreId !== undefined
      ? stores.find((s) => s.id === lockedStoreId)?.name ||
        `Cửa hàng #${lockedStoreId}`
      : null;

  return (
    <div className="rounded-3xl border border-line bg-container p-4 flex flex-wrap items-center justify-between gap-3 shadow-sm">
      <div className="flex flex-wrap items-center gap-2">
        {lockedStoreId === undefined ? (
          <select
            aria-label="Chọn cửa hàng"
            value={storeFilter ?? ''}
            onChange={(e) =>
              onStoreFilterChange(
                e.target.value ? Number(e.target.value) : undefined
              )
            }
            className="h-9 px-3 rounded-xl border border-line bg-muted/50 text-caption font-semibold text-fg outline-none cursor-pointer"
          >
            <option value="">Tất cả cửa hàng</option>
            {stores.map((st) => (
              <option key={st.id} value={st.id}>
                {st.name}
              </option>
            ))}
          </select>
        ) : (
          <span className="inline-flex items-center gap-1.5 h-9 px-3 rounded-xl bg-accent-tint border border-accent-strong/30 text-caption font-bold text-accent-strong">
            <StoreIcon className="w-3.5 h-3.5" />
            <span>{lockedName}</span>
          </span>
        )}

        <select
          aria-label="Loại sản phẩm"
          value={productTypeFilter}
          onChange={(e) => onProductTypeFilterChange(e.target.value)}
          className="h-9 px-3 rounded-xl border border-line bg-muted/50 text-caption font-semibold text-fg outline-none cursor-pointer"
        >
          <option value="ALL">Mọi nhóm hàng</option>
          <option value="PHONE">Điện thoại</option>
          <option value="ACCESSORY">Phụ kiện</option>
          <option value="COMPONENT">Linh kiện</option>
        </select>

        <select
          aria-label="Mức tồn kho"
          value={stockStatusFilter}
          onChange={(e) => onStockStatusFilterChange(e.target.value)}
          className="h-9 px-3 rounded-xl border border-line bg-muted/50 text-caption font-semibold text-fg outline-none cursor-pointer"
        >
          <option value="ALL">Mọi tình trạng tồn</option>
          <option value="IN_STOCK">Còn hàng</option>
          <option value="LOW_STOCK">Sắp hết hàng</option>
          <option value="OUT_OF_STOCK">Hết hàng</option>
        </select>
      </div>

      <div className="flex flex-wrap items-center gap-2">
        <div className="relative">
          <Search className="w-4 h-4 text-fg-subtle absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
          <input
            type="text"
            value={keyword}
            onChange={(e) => onKeywordChange(e.target.value)}
            placeholder="Tên sản phẩm, mã phiên bản..."
            className="h-9 pl-9 pr-3 w-56 rounded-xl border border-line bg-muted/50 focus:bg-container focus:border-fg text-caption text-fg outline-none"
          />
        </div>

        <Button
          variant="secondary"
          size="sm"
          onClick={onOpenGeneralLedger}
          leftIcon={<History className="w-3.5 h-3.5" />}
        >
          Lịch sử kho
        </Button>

        <Button
          variant="outline"
          size="sm"
          onClick={onRefresh}
          leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
        >
          Làm mới
        </Button>
      </div>
    </div>
  );
};
