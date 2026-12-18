import React, { useMemo } from 'react';
import { AlertTriangle, CheckCircle2, XCircle } from 'lucide-react';
import { ProductImage, ProductSku } from '@/types/models';
import { formatCurrencyVnd } from '@/utils/formatters';
import {
  VariantDimension,
  getSkuAttrValue,
  getSkuColor,
  sameAttrValue,
} from '@/utils/variantAttributes';

export interface VariantSelectorProps {
  skus: ProductSku[];
  images?: ProductImage[];
  dimensions: VariantDimension[];
  selectedAttributes: Record<string, string>;
  resolvedSku: ProductSku | null;
  skuStockOverride?: Record<number, number>;
  onSelectAttribute: (canonicalKey: string, value: string) => void;
  onSelectSkuDirect: (sku: ProductSku) => void;
}

type OptionAvailabilityState = 'IN_STOCK' | 'OUT_OF_STOCK' | 'NOT_CONFIGURED';

export const VariantSelector: React.FC<VariantSelectorProps> = ({
  skus,
  images = [],
  dimensions,
  selectedAttributes,
  resolvedSku,
  skuStockOverride = {},
  onSelectAttribute,
  onSelectSkuDirect,
}) => {
  const activeSkus = useMemo(
    () => skus.filter((s) => s.isActive !== false),
    [skus]
  );

  const getSkuAvailableQty = (sku: ProductSku): number => {
    if (skuStockOverride[sku.id] !== undefined) {
      return skuStockOverride[sku.id];
    }
    return sku.availableQuantity ?? 0;
  };

  // Resolve a mini thumbnail for each color button
  const colorThumbMap = useMemo(() => {
    const map = new Map<string, string>();
    for (const img of images) {
      if (img.colorLabel && img.imageUrl) {
        const key = img.colorLabel.trim().toLowerCase();
        if (!map.has(key)) {
          map.set(key, img.imageUrl);
        }
      }
    }
    for (const sku of activeSkus) {
      const c = getSkuColor(sku);
      if (c && sku.thumbnailUrl) {
        const key = c.toLowerCase();
        if (!map.has(key)) {
          map.set(key, sku.thumbnailUrl);
        }
      }
    }
    return map;
  }, [images, activeSkus]);

  // Evaluate what happens when dimension `dimKey` is set to `candidateVal` alongside current other selections
  const evaluateOption = (
    dimKey: string,
    candidateVal: string
  ): { state: OptionAvailabilityState; matchedSku: ProductSku | null } => {
    const hypo = { ...selectedAttributes, [dimKey]: candidateVal };
    const exactMatch =
      activeSkus.find((sku) =>
        dimensions.every((d) => {
          const target = hypo[d.canonicalKey];
          if (!target) return true;
          return sameAttrValue(getSkuAttrValue(sku, d.canonicalKey), target);
        })
      ) || null;

    if (exactMatch) {
      return {
        state: getSkuAvailableQty(exactMatch) > 0 ? 'IN_STOCK' : 'OUT_OF_STOCK',
        matchedSku: exactMatch,
      };
    }

    return { state: 'NOT_CONFIGURED', matchedSku: null };
  };

  const alternativeSkus = useMemo(() => {
    if (resolvedSku) return [];
    const primaryColor = selectedAttributes['color'];
    const sameColorSkus = primaryColor
      ? activeSkus.filter((s) => sameAttrValue(getSkuColor(s), primaryColor))
      : [];
    return sameColorSkus.length > 0 ? sameColorSkus : activeSkus.slice(0, 4);
  }, [resolvedSku, selectedAttributes, activeSkus]);

  if (activeSkus.length === 0) {
    return null;
  }

  // Fallback for products without structured variant_attributes (single SKU or named SKUs)
  if (dimensions.length === 0) {
    if (activeSkus.length <= 1) return null;
    return (
      <div className="rounded-3xl border border-line bg-container p-5 space-y-3 shadow-sm">
        <div className="text-caption font-bold uppercase tracking-wider text-fg">
          Chọn phiên bản ({activeSkus.length})
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
          {activeSkus.map((sku) => {
            const isSelected = resolvedSku?.id === sku.id;
            const stock = getSkuAvailableQty(sku);
            return (
              <button
                key={sku.id}
                type="button"
                onClick={() => onSelectSkuDirect(sku)}
                className={`p-3.5 rounded-2xl border text-left transition-all flex items-center justify-between gap-3 cursor-pointer ${
                  isSelected
                    ? 'border-fg bg-accent-tint/60 shadow-sm'
                    : 'border-line hover:border-line-strong bg-muted/30 hover:bg-container'
                }`}
              >
                <div className="min-w-0">
                  <div className="font-bold text-meta text-fg truncate">
                    {sku.name}
                  </div>
                  <div className="flex items-center gap-2 mt-0.5">
                    <span className="text-caption font-bold mono text-danger">
                      {formatCurrencyVnd(sku.salePrice)}
                    </span>
                    {stock <= 0 && (
                      <span className="text-[11px] font-semibold text-fg-muted">
                        • Tạm hết hàng
                      </span>
                    )}
                  </div>
                </div>
                {isSelected && (
                  <CheckCircle2 className="w-5 h-5 text-accent-strong shrink-0" />
                )}
              </button>
            );
          })}
        </div>
      </div>
    );
  }

  // Suggestions when user chooses a non-existent combination (e.g., 512GB + Đen on iPhone 15)
  const selectedSummaryText = dimensions
    .map((d) => selectedAttributes[d.canonicalKey])
    .filter(Boolean)
    .join(' • ');

  return (
    <div className="rounded-3xl border border-line bg-container p-5 space-y-4 shadow-sm">
      {dimensions.map((dim) => {
        const selectedVal = selectedAttributes[dim.canonicalKey] || '';
        const isColorDim = dim.canonicalKey === 'color';

        return (
          <div key={dim.canonicalKey} className="space-y-2.5">
            <div className="flex items-center justify-between gap-2 text-caption">
              <span className="font-bold text-fg">
                {dim.label}:{' '}
                <strong className="text-accent-strong font-bold">
                  {selectedVal || 'Chưa chọn'}
                </strong>
              </span>
              <span className="text-[11.5px] text-fg-subtle">
                {dim.values.length} tùy chọn
              </span>
            </div>

            <div className="flex flex-wrap gap-2.5">
              {dim.values.map((val) => {
                const isSelected = sameAttrValue(selectedVal, val);
                const { state, matchedSku } = evaluateOption(dim.canonicalKey, val);
                const thumbUrl = isColorDim
                  ? colorThumbMap.get(val.toLowerCase())
                  : undefined;

                return (
                  <button
                    key={val}
                    type="button"
                    onClick={() => onSelectAttribute(dim.canonicalKey, val)}
                    className={`relative px-3.5 py-2.5 rounded-2xl border text-left transition-all flex items-center gap-2.5 cursor-pointer ${
                      isSelected
                        ? state === 'NOT_CONFIGURED'
                          ? 'border-warning border-dashed bg-warning-tint/50 text-fg ring-2 ring-warning/25'
                          : 'border-fg bg-accent-tint/60 text-fg shadow-sm ring-2 ring-accent-strong/20'
                        : state === 'NOT_CONFIGURED'
                        ? 'border-line border-dashed bg-muted/20 text-fg-muted hover:border-line-strong'
                        : state === 'OUT_OF_STOCK'
                        ? 'border-line bg-muted/35 text-fg-muted hover:border-line-strong'
                        : 'border-line bg-container hover:border-fg/50 text-fg'
                    }`}
                  >
                    {thumbUrl && (
                      <img
                        src={thumbUrl}
                        alt={val}
                        className="w-8 h-8 rounded-lg object-contain bg-white border border-line p-0.5 shrink-0"
                      />
                    )}

                    <div className="min-w-0">
                      <div className="text-caption font-bold leading-tight flex items-center gap-1.5">
                        <span>{val}</span>
                        {isSelected && state !== 'NOT_CONFIGURED' && (
                          <CheckCircle2 className="w-3.5 h-3.5 text-accent-strong shrink-0" />
                        )}
                      </div>

                      {!isColorDim && matchedSku && (
                        <div className="mono text-[11px] font-semibold text-danger mt-0.5">
                          {formatCurrencyVnd(matchedSku.salePrice)}
                        </div>
                      )}

                      {state === 'OUT_OF_STOCK' && (
                        <div className="text-[10.5px] font-semibold text-danger mt-0.5">
                          Tạm hết hàng
                        </div>
                      )}

                      {state === 'NOT_CONFIGURED' && (
                        <div className="text-[10.5px] font-medium text-fg-subtle mt-0.5">
                          Không có bản này
                        </div>
                      )}
                    </div>
                  </button>
                );
              })}
            </div>
          </div>
        );
      })}

      {/* Explicit Distinction Banner: Non-existent Combination vs Out-of-Stock SKU */}
      {!resolvedSku ? (
        <div className="p-3.5 rounded-2xl border border-warning/40 bg-warning-tint/60 space-y-2.5 text-caption">
          <div className="flex items-start gap-2 text-fg font-semibold">
            <AlertTriangle className="w-4 h-4 text-warning shrink-0 mt-0.5" />
            <div>
              <div>
                Phiên bản <strong>{selectedSummaryText}</strong> không có trong danh mục kinh doanh của sản phẩm này.
              </div>
              <div className="text-[11.5px] text-fg-muted font-normal mt-0.5">
                Vui lòng chọn một trong các phiên bản chính hãng đang được mở bán bên dưới:
              </div>
            </div>
          </div>

          {alternativeSkus.length > 0 && (
            <div className="flex flex-wrap gap-2 pt-0.5">
              {alternativeSkus.map((alt) => {
                const stock = getSkuAvailableQty(alt);
                return (
                  <button
                    key={alt.id}
                    type="button"
                    onClick={() => onSelectSkuDirect(alt)}
                    className="px-3 py-1.5 rounded-xl border border-line-strong bg-container hover:bg-hover text-caption font-semibold text-fg flex items-center gap-2 cursor-pointer"
                  >
                    <span>{alt.name}</span>
                    <span className="mono text-danger font-bold">
                      {formatCurrencyVnd(alt.salePrice)}
                    </span>
                    {stock <= 0 && (
                      <span className="text-[10.5px] text-fg-muted">(Hết hàng)</span>
                    )}
                  </button>
                );
              })}
            </div>
          )}
        </div>
      ) : (
        getSkuAvailableQty(resolvedSku) <= 0 && (
          <div className="p-3 rounded-2xl border border-danger/30 bg-danger-tint/50 flex items-center gap-2 text-caption text-danger font-semibold">
            <XCircle className="w-4 h-4 shrink-0" />
            <span>
              Phiên bản <strong>{resolvedSku.name}</strong> ({resolvedSku.skuCode}) hiện đang tạm hết hàng tại các chi nhánh. Bạn có thể chọn màu sắc hoặc dung lượng khác còn hàng.
            </span>
          </div>
        )
      )}
    </div>
  );
};
