import React from 'react';
import { Plus, RefreshCw, Search } from 'lucide-react';
import { PosCatalogSku } from '@/services/posAndInventoryService';
import { Button } from '@/components/ui/Button';
import { LoadingState, EmptyState } from '@/components/ui/StateViews';
import { formatCurrencyVnd } from '@/utils/formatters';

interface PosCatalogGridProps {
  items: PosCatalogSku[];
  isLoading: boolean;
  keyword: string;
  onKeywordChange: (val: string) => void;
  onSearch: () => void;
  onAddToCart: (sku: PosCatalogSku) => void;
}

export const PosCatalogGrid: React.FC<PosCatalogGridProps> = ({
  items,
  isLoading,
  keyword,
  onKeywordChange,
  onSearch,
  onAddToCart,
}) => {
  return (
    <div className="space-y-4">
      <form
        onSubmit={(e) => {
          e.preventDefault();
          onSearch();
        }}
        className="rounded-3xl border border-line bg-container p-3.5 flex items-center gap-2 shadow-sm"
      >
        <div className="relative flex-1">
          <Search className="w-4 h-4 text-fg-subtle absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none" />
          <input
            type="text"
            value={keyword}
            onChange={(e) => onKeywordChange(e.target.value)}
            placeholder="Tìm tên máy, mã sản phẩm hoặc mã vạch..."
            className="w-full h-10 pl-10 pr-3 rounded-xl border border-line bg-muted/40 focus:bg-container focus:border-fg text-caption text-fg outline-none"
          />
        </div>
        <Button type="submit" variant="primary" size="md">
          Tìm
        </Button>
        <Button
          variant="outline"
          size="md"
          onClick={onSearch}
          leftIcon={<RefreshCw className="w-4 h-4" />}
        >
          Làm mới
        </Button>
      </form>

      {isLoading ? (
        <LoadingState message="Đang tải danh mục hàng tại quầy..." rows={4} />
      ) : items.length === 0 ? (
        <EmptyState
          title="Không tìm thấy sản phẩm"
          description="Thử tìm với từ khóa khác hoặc kiểm tra tồn kho cửa hàng."
        />
      ) : (
        <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-3 gap-3">
          {items.map((sku) => {
            const inStock = sku.availableQuantity > 0;
            return (
              <div
                key={sku.skuId}
                className={`rounded-2xl border bg-container p-3.5 flex flex-col justify-between gap-3 transition-all ${
                  inStock
                    ? 'border-line hover:border-fg/40 shadow-xs'
                    : 'border-line opacity-60'
                }`}
              >
                <div className="flex items-start gap-3">
                  <img
                    src={sku.thumbnailUrl}
                    alt={sku.productName}
                    className="w-14 h-14 rounded-xl border border-line bg-muted/40 p-1.5 object-contain shrink-0"
                  />
                  <div className="min-w-0 flex-1">
                    <div className="text-[11px] font-semibold text-fg-muted">
                      {sku.brandName} • <span className="mono">{sku.skuCode}</span>
                    </div>
                    <div className="font-bold text-caption text-fg line-clamp-2 mt-0.5">
                      {sku.productName}
                    </div>
                    <div className="text-[11.5px] text-fg-muted truncate">
                      {sku.skuName}
                    </div>
                  </div>
                </div>

                <div className="pt-2.5 border-t border-line flex items-center justify-between gap-2">
                  <div>
                    <div className="mono font-extrabold text-meta text-danger">
                      {formatCurrencyVnd(sku.salePrice)}
                    </div>
                    <div
                      className={`text-[11px] font-semibold ${
                        inStock ? 'text-success' : 'text-danger'
                      }`}
                    >
                      {inStock
                        ? `Sẵn có: ${sku.availableQuantity}`
                        : 'Hết hàng tại quầy'}
                    </div>
                  </div>

                  <Button
                    variant="primary"
                    size="sm"
                    disabled={!inStock}
                    onClick={() => onAddToCart(sku)}
                    leftIcon={<Plus className="w-3.5 h-3.5" />}
                  >
                    Chọn
                  </Button>
                </div>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
};
