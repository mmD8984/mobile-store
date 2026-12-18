import React, { useMemo } from 'react';
import {
  ArrowUpDown,
  Cpu,
  RotateCcw,
  Search,
  SlidersHorizontal,
  Smartphone,
  X,
} from 'lucide-react';
import { ProductType } from '@/types/enums';
import { DeviceModelItem, SpecFilterTemplateField } from '@/types/models';

export type PriceRangeFilter =
  | 'ALL'
  | 'UNDER_5M'
  | 'FROM_5M_TO_10M'
  | 'FROM_10M_TO_20M'
  | 'OVER_20M'
  | 'CUSTOM';

export type StockFilter = 'ALL' | 'IN_STOCK' | 'OUT_OF_STOCK';

export type SortOption =
  | 'DEFAULT'
  | 'PRICE_ASC'
  | 'PRICE_DESC'
  | 'DISCOUNT_DESC'
  | 'RATING_DESC'
  | 'NEWEST';

interface ProductFilterBarProps {
  selectedType: ProductType | 'ALL';
  onSelectType: (type: ProductType | 'ALL') => void;
  categoryCounts: Record<'ALL' | ProductType, number>;
  subcategories: Array<{ id: number; name: string; slug: string; count: number }>;
  selectedCategorySlug: string;
  onSelectCategory: (slug: string) => void;
  brands: Array<{ name: string; slug: string; count: number }>;
  selectedBrand: string;
  onSelectBrand: (brandName: string) => void;
  specTemplate?: SpecFilterTemplateField[];
  selectedSpecs?: Record<string, string>;
  onToggleSpec?: (key: string, value: string) => void;
  deviceModels?: DeviceModelItem[];
  selectedDeviceBrandSlug?: string;
  onSelectDeviceBrandSlug?: (brandSlug: string) => void;
  selectedDeviceModelSlug?: string;
  onSelectDeviceModelSlug?: (modelSlug: string) => void;
  priceRange: PriceRangeFilter;
  onPriceRangeChange: (range: PriceRangeFilter) => void;
  customMinPrice: string;
  customMaxPrice: string;
  onCustomMinPriceChange: (val: string) => void;
  onCustomMaxPriceChange: (val: string) => void;
  stockFilter: StockFilter;
  onStockFilterChange: (stock: StockFilter) => void;
  sortBy: SortOption;
  onSortChange: (sort: SortOption) => void;
  keyword: string;
  onKeywordChange: (val: string) => void;
  hasActiveFilters: boolean;
  onClearAll: () => void;
  totalFilteredCount: number;
  isFetchingPage?: boolean;
}

export const ProductFilterBar: React.FC<ProductFilterBarProps> = ({
  selectedType,
  onSelectType,
  categoryCounts,
  subcategories,
  selectedCategorySlug,
  onSelectCategory,
  brands,
  selectedBrand,
  onSelectBrand,
  specTemplate = [],
  selectedSpecs = {},
  onToggleSpec,
  deviceModels = [],
  selectedDeviceBrandSlug = 'ALL',
  onSelectDeviceBrandSlug,
  selectedDeviceModelSlug = 'ALL',
  onSelectDeviceModelSlug,
  priceRange,
  onPriceRangeChange,
  customMinPrice,
  customMaxPrice,
  onCustomMinPriceChange,
  onCustomMaxPriceChange,
  stockFilter,
  onStockFilterChange,
  sortBy,
  onSortChange,
  keyword,
  onKeywordChange,
  hasActiveFilters,
  onClearAll,
  totalFilteredCount,
  isFetchingPage = false,
}) => {
  const typeTabs: Array<{ value: ProductType | 'ALL'; label: string }> = [
    { value: 'ALL', label: `Tất cả (${categoryCounts.ALL})` },
    { value: 'PHONE', label: `Điện thoại (${categoryCounts.PHONE})` },
    { value: 'ACCESSORY', label: `Phụ kiện (${categoryCounts.ACCESSORY})` },
    { value: 'COMPONENT', label: `Linh kiện (${categoryCounts.COMPONENT})` },
  ];

  const pricePills: Array<{ value: PriceRangeFilter; label: string }> = [
    { value: 'ALL', label: 'Mọi mức giá' },
    { value: 'UNDER_5M', label: 'Dưới 5 triệu' },
    { value: 'FROM_5M_TO_10M', label: '5 – 10 triệu' },
    { value: 'FROM_10M_TO_20M', label: '10 – 20 triệu' },
    { value: 'OVER_20M', label: 'Trên 20 triệu' },
    { value: 'CUSTOM', label: 'Tùy chọn giá' },
  ];

  const deviceBrands = useMemo(() => {
    const map = new Map<string, string>();
    for (const dm of deviceModels) {
      const slug = dm.brandSlug || dm.brandName.toLowerCase();
      if (!map.has(slug)) {
        map.set(slug, dm.brandName);
      }
    }
    return Array.from(map.entries()).map(([slug, name]) => ({ slug, name }));
  }, [deviceModels]);

  const filteredDeviceModels = useMemo(() => {
    if (!selectedDeviceBrandSlug || selectedDeviceBrandSlug === 'ALL') {
      return deviceModels;
    }
    return deviceModels.filter(
      (dm) =>
        (dm.brandSlug || dm.brandName.toLowerCase()) === selectedDeviceBrandSlug
    );
  }, [deviceModels, selectedDeviceBrandSlug]);

  const showDeviceSelector =
    deviceModels.length > 0 &&
    (selectedType === 'ACCESSORY' ||
      selectedType === 'COMPONENT' ||
      selectedType === 'ALL' ||
      selectedDeviceModelSlug !== 'ALL');

  return (
    <div className="rounded-3xl border border-line bg-container p-4 sm:p-5 space-y-4 shadow-sm">
      {/* Row 1: Type Tabs + Keyword + Sort */}
      <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-3">
        <div className="flex items-center gap-1.5 flex-wrap">
          {typeTabs.map((tab) => (
            <button
              key={tab.value}
              type="button"
              onClick={() => onSelectType(tab.value)}
              className={`h-9 px-3.5 rounded-xl text-caption font-semibold border transition-colors cursor-pointer ${
                selectedType === tab.value
                  ? 'bg-primary text-on-primary border-primary'
                  : 'bg-muted/50 text-fg-muted border-line hover:text-fg'
              }`}
            >
              {tab.label}
            </button>
          ))}
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="relative flex-1 sm:flex-initial sm:w-60">
            <Search className="w-4 h-4 text-fg-subtle absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
            <input
              type="text"
              value={keyword}
              onChange={(e) => onKeywordChange(e.target.value)}
              placeholder="Lọc nhanh tên máy, hãng..."
              className="w-full h-9 pl-9 pr-8 rounded-xl border border-line bg-muted/40 focus:bg-container focus:border-fg text-caption text-fg outline-none"
            />
            {keyword && (
              <button
                type="button"
                onClick={() => onKeywordChange('')}
                className="absolute right-2.5 top-1/2 -translate-y-1/2 text-fg-subtle hover:text-fg cursor-pointer"
              >
                <X className="w-3.5 h-3.5" />
              </button>
            )}
          </div>

          <div className="inline-flex items-center gap-1.5">
            <ArrowUpDown className="w-3.5 h-3.5 text-fg-subtle hidden sm:inline" />
            <select
              aria-label="Sắp xếp sản phẩm"
              value={sortBy}
              onChange={(e) => onSortChange(e.target.value as SortOption)}
              className="h-9 px-3 rounded-xl border border-line bg-muted/50 text-caption font-semibold text-fg outline-none cursor-pointer"
            >
              <option value="DEFAULT">Nổi bật</option>
              <option value="PRICE_ASC">Giá thấp đến cao</option>
              <option value="PRICE_DESC">Giá cao đến thấp</option>
              <option value="DISCOUNT_DESC">Ưu đãi nhiều nhất</option>
              <option value="RATING_DESC">Đánh giá cao</option>
              <option value="NEWEST">Mới cập nhật</option>
            </select>
          </div>
        </div>
      </div>

      {/* Row 2: Subcategories */}
      {subcategories.length > 0 && (
        <div className="flex items-center gap-1.5 flex-wrap pt-1 border-t border-line/60">
          <span className="text-[11.5px] font-semibold text-fg-subtle mr-1">
            Danh mục:
          </span>
          {subcategories.map((cat) => {
            const active = selectedCategorySlug === cat.slug;
            return (
              <button
                key={cat.id}
                type="button"
                onClick={() => onSelectCategory(cat.slug)}
                className={`px-3 py-1 rounded-xl text-[12px] font-semibold border transition-colors cursor-pointer ${
                  active
                    ? 'border-fg bg-accent-tint text-fg'
                    : 'border-line bg-muted/40 text-fg-muted hover:text-fg'
                }`}
              >
                {cat.name}
              </button>
            );
          })}
        </div>
      )}

      {/* Row 3: Brands */}
      {brands.length > 0 && (
        <div className="flex items-center gap-1.5 flex-wrap">
          <span className="text-[11.5px] font-semibold text-fg-subtle mr-1">
            Thương hiệu:
          </span>
          {brands.map((b) => {
            const active = selectedBrand === b.name;
            return (
              <button
                key={b.slug}
                type="button"
                onClick={() => onSelectBrand(b.name)}
                className={`px-3 py-1 rounded-xl text-[12px] font-semibold border transition-colors cursor-pointer ${
                  active
                    ? 'border-fg bg-accent-tint text-fg'
                    : 'border-line bg-container text-fg-muted hover:text-fg'
                }`}
              >
                {b.name} ({b.count})
              </button>
            );
          })}
        </div>
      )}

      {/* Row 3b: Dynamic Technical Specification Filters per Category */}
      {specTemplate.length > 0 && onToggleSpec && (
        <div className="rounded-2xl bg-muted/35 border border-line/70 p-3 space-y-2.5">
          <div className="flex items-center gap-1.5 text-[12px] font-bold text-fg">
            <Cpu className="w-3.5 h-3.5 text-accent-strong" />
            <span>Bộ lọc thông số kỹ thuật chuyên sâu</span>
          </div>
          <div className="space-y-2">
            {specTemplate.map((field) => {
              if (!field.values || field.values.length === 0) return null;
              const currentVal = selectedSpecs[field.key] || '';
              return (
                <div key={field.key} className="flex flex-wrap items-center gap-1.5">
                  <span className="text-[11.5px] font-semibold text-fg-muted min-w-[115px]">
                    {field.label}:
                  </span>
                  {field.values.map((rawVal) => {
                    const strVal = String(rawVal);
                    const displayVal =
                      rawVal === true || strVal === 'true'
                        ? 'Có hỗ trợ'
                        : rawVal === false || strVal === 'false'
                        ? 'Không'
                        : strVal;
                    const active = currentVal === strVal;
                    return (
                      <button
                        key={strVal}
                        type="button"
                        onClick={() => onToggleSpec(field.key, strVal)}
                        className={`px-2.5 py-1 rounded-lg text-[11.5px] font-semibold border transition-colors cursor-pointer ${
                          active
                            ? 'border-fg bg-primary text-on-primary'
                            : 'border-line bg-container text-fg-muted hover:text-fg'
                        }`}
                      >
                        {displayVal}
                      </button>
                    );
                  })}
                </div>
              );
            })}
          </div>
        </div>
      )}

      {/* Row 3c: Device Compatibility Selector for Accessories & Parts */}
      {showDeviceSelector && onSelectDeviceModelSlug && (
        <div className="rounded-2xl bg-accent-tint/35 border border-accent-strong/25 p-3 flex flex-col sm:flex-row sm:items-center justify-between gap-2.5">
          <div className="flex items-center gap-2">
            <Smartphone className="w-4 h-4 text-accent-strong shrink-0" />
            <div>
              <span className="text-[12.5px] font-bold text-fg">
                Chọn dòng điện thoại của bạn
              </span>
              <span className="hidden md:inline text-[11.5px] text-fg-muted ml-1.5">
                — Tìm nhanh ốp lưng, kính cường lực, củ cáp sạc tương thích chuẩn xác
              </span>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            {onSelectDeviceBrandSlug && (
              <select
                aria-label="Chọn hãng điện thoại đang dùng"
                value={selectedDeviceBrandSlug}
                onChange={(e) => {
                  onSelectDeviceBrandSlug(e.target.value);
                  onSelectDeviceModelSlug('ALL');
                }}
                className="h-8 px-2.5 rounded-xl border border-line bg-container text-[12px] font-semibold text-fg outline-none cursor-pointer"
              >
                <option value="ALL">Mọi hãng máy</option>
                {deviceBrands.map((b) => (
                  <option key={b.slug} value={b.slug}>
                    {b.name}
                  </option>
                ))}
              </select>
            )}

            <select
              aria-label="Chọn dòng máy tương thích"
              value={selectedDeviceModelSlug}
              onChange={(e) => onSelectDeviceModelSlug(e.target.value)}
              className="h-8 px-2.5 rounded-xl border border-line bg-container text-[12px] font-semibold text-fg outline-none cursor-pointer min-w-[180px]"
            >
              <option value="ALL">-- Chọn dòng máy của bạn --</option>
              {filteredDeviceModels.map((dm) => (
                <option key={dm.id} value={dm.slug}>
                  {dm.brandName} {dm.modelName}
                </option>
              ))}
            </select>

            {selectedDeviceModelSlug !== 'ALL' && (
              <button
                type="button"
                onClick={() => onSelectDeviceModelSlug('ALL')}
                className="h-8 px-2.5 rounded-xl bg-container border border-line text-[11.5px] font-semibold text-danger hover:bg-danger-tint cursor-pointer"
              >
                Bỏ chọn máy
              </button>
            )}
          </div>
        </div>
      )}

      {/* Row 4: Price Range & Stock Status */}
      <div className="flex flex-wrap items-center justify-between gap-3 pt-2 border-t border-line/60">
        <div className="flex flex-wrap items-center gap-1.5">
          <SlidersHorizontal className="w-3.5 h-3.5 text-fg-subtle mr-1" />
          {pricePills.map((p) => (
            <button
              key={p.value}
              type="button"
              onClick={() => onPriceRangeChange(p.value)}
              className={`px-2.5 py-1 rounded-lg text-[12px] font-semibold border transition-colors cursor-pointer ${
                priceRange === p.value
                  ? 'border-fg bg-primary text-on-primary'
                  : 'border-line bg-muted/40 text-fg-muted hover:text-fg'
              }`}
            >
              {p.label}
            </button>
          ))}

          {priceRange === 'CUSTOM' && (
            <div className="flex items-center gap-1.5 ml-1">
              <input
                type="number"
                min={0}
                step={500000}
                value={customMinPrice}
                onChange={(e) => onCustomMinPriceChange(e.target.value)}
                placeholder="Giá từ (₫)"
                className="w-28 h-8 px-2.5 rounded-lg border border-line bg-container text-[12px] mono text-fg outline-none"
              />
              <span className="text-fg-subtle">–</span>
              <input
                type="number"
                min={0}
                step={500000}
                value={customMaxPrice}
                onChange={(e) => onCustomMaxPriceChange(e.target.value)}
                placeholder="Đến (₫)"
                className="w-28 h-8 px-2.5 rounded-lg border border-line bg-container text-[12px] mono text-fg outline-none"
              />
            </div>
          )}
        </div>

        <div className="flex items-center gap-2">
          <select
            aria-label="Lọc tình trạng hàng"
            value={stockFilter}
            onChange={(e) => onStockFilterChange(e.target.value as StockFilter)}
            className="h-8 px-2.5 rounded-lg border border-line bg-muted/40 text-[12px] font-semibold text-fg outline-none cursor-pointer"
          >
            <option value="ALL">Mọi tình trạng hàng</option>
            <option value="IN_STOCK">Còn hàng sẵn</option>
            <option value="OUT_OF_STOCK">Tạm hết hàng</option>
          </select>

          <span className="text-[12px] text-fg-muted">
            {isFetchingPage ? (
              <span className="text-accent-strong font-medium">Đang lọc...</span>
            ) : (
              <>
                Tìm thấy <strong className="text-fg mono">{totalFilteredCount}</strong> sản phẩm
              </>
            )}
          </span>

          {hasActiveFilters && (
            <button
              type="button"
              onClick={onClearAll}
              className="inline-flex items-center gap-1 h-8 px-2.5 rounded-lg bg-danger-tint text-danger text-[12px] font-semibold hover:opacity-90 cursor-pointer"
            >
              <RotateCcw className="w-3 h-3" />
              <span>Bỏ lọc</span>
            </button>
          )}
        </div>
      </div>
    </div>
  );
};
