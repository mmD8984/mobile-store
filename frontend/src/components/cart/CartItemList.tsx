import React from 'react';
import { Link } from 'react-router-dom';
import { AlertCircle, Gift, ImageOff, Minus, Plus, Trash2, Zap } from 'lucide-react';
import { CartItem } from '@/types/models';
import { formatCurrencyVnd } from '@/utils/formatters';
import { formatVariantBadges } from '@/utils/variantAttributes';

interface CartItemListProps {
  items: CartItem[];
  allSelected: boolean;
  selectedCount: number;
  onToggleSelectAll: (checked: boolean) => void;
  onRemoveSelectedBatch: () => void;
  onToggleSelectItem: (skuId: number, checked: boolean, cartItemId?: number) => void;
  onUpdateQuantity: (skuId: number, nextQty: number, cartItemId?: number) => void;
  onRemoveItem: (skuId: number, cartItemId?: number) => void;
}

export const CartItemList: React.FC<CartItemListProps> = ({
  items,
  allSelected,
  selectedCount,
  onToggleSelectAll,
  onRemoveSelectedBatch,
  onToggleSelectItem,
  onUpdateQuantity,
  onRemoveItem,
}) => {
  return (
    <div className="rounded-3xl border border-line bg-container overflow-hidden shadow-sm">
      {/* Header Toolbar */}
      <div className="px-5 py-3.5 bg-muted/40 border-b border-line flex items-center justify-between gap-3 text-caption">
        <label className="inline-flex items-center gap-2.5 font-semibold text-fg cursor-pointer select-none">
          <input
            type="checkbox"
            checked={allSelected}
            onChange={(e) => onToggleSelectAll(e.target.checked)}
            className="w-4 h-4 rounded accent-emerald-600 cursor-pointer"
          />
          <span>Chọn tất cả ({items.length} sản phẩm)</span>
        </label>

        {selectedCount > 0 && (
          <button
            type="button"
            onClick={onRemoveSelectedBatch}
            className="inline-flex items-center gap-1.5 text-danger font-semibold hover:underline cursor-pointer"
          >
            <Trash2 className="w-3.5 h-3.5" />
            <span>Xóa mục đã chọn ({selectedCount})</span>
          </button>
        )}
      </div>

      {/* Items */}
      <div className="divide-y divide-line">
        {items.map((item) => {
          const hasSavings = item.listPrice > item.unitPrice;
          const lineTotal = item.lineSubtotal ?? item.unitPrice * item.quantity;
          const variantBadges = formatVariantBadges(item.variantAttributes);
          const rowKey = item.id ? `row-${item.id}` : `sku-${item.skuId}`;

          return (
            <div
              key={rowKey}
              className={`p-4 sm:p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4 transition-colors ${
                item.selected ? 'bg-container' : 'bg-muted/20 opacity-80'
              }`}
            >
              <div className="flex items-start sm:items-center gap-3.5 min-w-0">
                <input
                  type="checkbox"
                  checked={Boolean(item.selected)}
                  disabled={Boolean(item.isDiscontinued)}
                  onChange={(e) =>
                    onToggleSelectItem(item.skuId, e.target.checked, item.id)
                  }
                  className="mt-2 sm:mt-0 w-4 h-4 rounded accent-emerald-600 cursor-pointer shrink-0"
                />

                {item.thumbnailUrl ? (
                  <img
                    src={item.thumbnailUrl}
                    alt={item.productName}
                    className="w-16 h-16 sm:w-20 sm:h-20 rounded-2xl border border-line bg-muted/40 p-2 object-contain shrink-0"
                  />
                ) : (
                  <div className="w-16 h-16 sm:w-20 sm:h-20 rounded-2xl border border-line bg-muted/40 flex items-center justify-center text-fg-subtle shrink-0">
                    <ImageOff className="w-5 h-5" />
                  </div>
                )}

                <div className="min-w-0 space-y-1.5">
                  <div className="flex flex-wrap items-center gap-1.5">
                    {item.isComboDiscountApplied && (
                      <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-success-tint text-success text-[10.5px] font-bold">
                        <Gift className="w-3 h-3" />
                        <span>Ưu đãi mua kèm</span>
                      </span>
                    )}
                    {item.isFlashSaleApplied && (
                      <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-danger text-white text-[10.5px] font-bold">
                        <Zap className="w-3 h-3 fill-current" />
                        <span>Giá Giờ vàng</span>
                      </span>
                    )}
                  </div>

                  {item.productSlug ? (
                    <Link
                      to={`/products/${item.productSlug}`}
                      className="font-bold text-meta text-fg hover:text-link line-clamp-2 no-underline"
                    >
                      {item.productName}
                    </Link>
                  ) : (
                    <div className="font-bold text-meta text-fg line-clamp-2">
                      {item.productName}
                    </div>
                  )}

                  {variantBadges.length > 0 ? (
                    <div className="flex flex-wrap items-center gap-1.5">
                      {variantBadges.map((b) => (
                        <span
                          key={b.canonicalKey}
                          className="px-2 py-0.5 rounded-lg bg-muted border border-line text-[11.5px] font-medium text-fg"
                        >
                          <span className="text-fg-muted">{b.label}:</span>{' '}
                          <strong>{b.value}</strong>
                        </span>
                      ))}
                      <span className="mono text-[11px] text-fg-subtle">
                        ({item.skuCode})
                      </span>
                    </div>
                  ) : (
                    <div className="text-caption text-fg-muted">
                      Phiên bản: <strong className="text-fg">{item.skuName}</strong>{' '}
                      <span className="mono text-[11px] text-fg-subtle">
                        ({item.skuCode})
                      </span>
                    </div>
                  )}

                  <div className="flex items-baseline gap-2 flex-wrap">
                    <span className="mono font-bold text-danger text-meta">
                      {formatCurrencyVnd(item.unitPrice)}
                    </span>
                    {hasSavings && (
                      <span className="mono text-caption text-fg-subtle line-through">
                        {formatCurrencyVnd(item.listPrice)}
                      </span>
                    )}
                  </div>

                  {(item.isDiscontinued || item.insufficientStock) && (
                    <div className="inline-flex items-center gap-1 text-[11.5px] font-semibold text-danger">
                      <AlertCircle className="w-3.5 h-3.5" />
                      <span>
                        {item.isDiscontinued
                          ? 'Sản phẩm đã ngừng kinh doanh'
                          : 'Số lượng vượt quá tồn kho hiện có'}
                      </span>
                    </div>
                  )}
                </div>
              </div>

              <div className="flex items-center justify-between sm:justify-end gap-4 pl-7 sm:pl-0 shrink-0">
                <div className="inline-flex items-center rounded-xl border border-line bg-muted/40 p-1">
                  <button
                    type="button"
                    disabled={item.quantity <= 1}
                    onClick={() =>
                      onUpdateQuantity(item.skuId, item.quantity - 1, item.id)
                    }
                    className="w-7 h-7 rounded-lg hover:bg-container disabled:opacity-40 flex items-center justify-center text-fg cursor-pointer"
                  >
                    <Minus className="w-3.5 h-3.5" />
                  </button>
                  <span className="w-9 text-center mono font-bold text-caption text-fg">
                    {item.quantity}
                  </span>
                  <button
                    type="button"
                    onClick={() =>
                      onUpdateQuantity(item.skuId, item.quantity + 1, item.id)
                    }
                    className="w-7 h-7 rounded-lg hover:bg-container flex items-center justify-center text-fg cursor-pointer"
                  >
                    <Plus className="w-3.5 h-3.5" />
                  </button>
                </div>

                <div className="text-right min-w-[110px]">
                  <div className="text-[11px] text-fg-subtle">Thành tiền</div>
                  <div className="mono font-bold text-meta text-fg">
                    {formatCurrencyVnd(lineTotal)}
                  </div>
                </div>

                <button
                  type="button"
                  onClick={() => onRemoveItem(item.skuId, item.id)}
                  aria-label="Xóa sản phẩm"
                  className="w-8 h-8 rounded-xl hover:bg-danger-tint text-fg-muted hover:text-danger flex items-center justify-center transition-colors cursor-pointer"
                >
                  <Trash2 className="w-4 h-4" />
                </button>
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );
};
