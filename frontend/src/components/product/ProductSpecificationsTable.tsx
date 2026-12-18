import React, { useMemo, useState } from 'react';
import { ChevronDown, ChevronUp, Cpu, SlidersHorizontal } from 'lucide-react';
import { Product, ProductSku } from '@/types/models';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { formatVariantBadges } from '@/utils/variantAttributes';

export interface ProductSpecificationsTableProps {
  product: Product;
  selectedSku?: ProductSku | null;
}

interface SpecRow {
  key: string;
  value: string;
  isSkuDynamic?: boolean;
}

interface SpecGroup {
  title: string;
  rows: SpecRow[];
}

function classifySpecGroup(key: string, isPhone: boolean): string {
  const low = key.toLowerCase();
  if (!isPhone) {
    if (
      low.includes('tương thích') ||
      low.includes('kết nối') ||
      low.includes('cổng') ||
      low.includes('chuẩn') ||
      low.includes('bluetooth')
    ) {
      return 'Kết nối & Tương thích';
    }
    if (
      low.includes('chất liệu') ||
      low.includes('kích thước') ||
      low.includes('khối lượng') ||
      low.includes('trọng lượng') ||
      low.includes('màu') ||
      low.includes('chiều dài') ||
      low.includes('trong hộp') ||
      low.includes('bảo hành')
    ) {
      return 'Thiết kế, Quy cách & Bảo hành';
    }
    return 'Thông số kỹ thuật chính';
  }

  if (
    low.includes('màn hình') ||
    low.includes('tấm nền') ||
    low.includes('độ phân giải') ||
    low.includes('tần số quét') ||
    low.includes('độ sáng') ||
    low.includes('mặt kính')
  ) {
    return 'Màn hình & Hiển thị';
  }
  if (
    low.includes('camera') ||
    low.includes('quay phim') ||
    low.includes('quay video')
  ) {
    return 'Camera & Quay video';
  }
  if (
    low.includes('vi xử lý') ||
    low.includes('chip') ||
    low.includes('cpu') ||
    low.includes('gpu') ||
    low.includes('ram') ||
    low.includes('bộ nhớ') ||
    low.includes('dung lượng') ||
    low.includes('hệ điều hành')
  ) {
    return 'Vi xử lý, Bộ nhớ & Hệ điều hành';
  }
  if (low.includes('pin') || low.includes('sạc')) {
    return 'Pin & Công nghệ sạc';
  }
  if (
    low.includes('sim') ||
    low.includes('mạng') ||
    low.includes('wi-fi') ||
    low.includes('wifi') ||
    low.includes('bluetooth') ||
    low.includes('nfc') ||
    low.includes('định vị') ||
    low.includes('gps') ||
    low.includes('cảm biến') ||
    low.includes('bảo mật')
  ) {
    return 'Kết nối, SIM & Bảo mật';
  }
  return 'Thiết kế, Độ bền & Hộp máy';
}

const PHONE_GROUP_ORDER = [
  'Màn hình & Hiển thị',
  'Vi xử lý, Bộ nhớ & Hệ điều hành',
  'Camera & Quay video',
  'Pin & Công nghệ sạc',
  'Kết nối, SIM & Bảo mật',
  'Thiết kế, Độ bền & Hộp máy',
];

const ACCESSORY_GROUP_ORDER = [
  'Thông số kỹ thuật chính',
  'Kết nối & Tương thích',
  'Thiết kế, Quy cách & Bảo hành',
];

export const ProductSpecificationsTable: React.FC<
  ProductSpecificationsTableProps
> = ({ product, selectedSku }) => {
  const [modalOpen, setModalOpen] = useState(false);
  const [inlineExpanded, setInlineExpanded] = useState(false);

  const isPhone = product.productType === 'PHONE';

  const { flatRows, groups } = useMemo(() => {
    const rawMap = new Map<string, { value: string; isSkuDynamic?: boolean }>();

    // 1. Parent product specifications
    for (const [k, v] of Object.entries(product.specifications || {})) {
      if (v === null || v === undefined || String(v).trim() === '') continue;
      const valStr =
        typeof v === 'boolean' ? (v ? 'Có' : 'Không') : String(v).trim();
      rawMap.set(k.trim(), { value: valStr, isSkuDynamic: false });
    }

    // 2. Selected SKU techSpecs overrides (skip internal ASCII filter keys like 5g/ram/rom/refresh_rate)
    const INTERNAL_FILTER_KEYS = new Set([
      '5g',
      'ram',
      'rom',
      'storage',
      'refresh_rate',
      'charging_watt',
      'magsafe',
      'compatible_series',
      'port_type',
      'screen_size',
      'battery',
      'network',
      'os',
    ]);
    if (selectedSku?.techSpecs) {
      const skuRam =
        selectedSku.techSpecs['ram'] ?? selectedSku.techSpecs['RAM'];
      if (skuRam && String(skuRam).trim() !== '') {
        let ramKey = 'Dung lượng RAM';
        for (const existingKey of rawMap.keys()) {
          if (existingKey.toLowerCase().includes('ram')) {
            ramKey = existingKey;
            break;
          }
        }
        if (rawMap.has(ramKey) || isPhone) {
          rawMap.set(ramKey, {
            value: String(skuRam).trim(),
            isSkuDynamic: true,
          });
        }
      }

      for (const [k, v] of Object.entries(selectedSku.techSpecs)) {
        if (v === null || v === undefined || String(v).trim() === '') continue;
        if (INTERNAL_FILTER_KEYS.has(k.trim().toLowerCase())) continue;
        const valStr =
          typeof v === 'boolean' ? (v ? 'Có' : 'Không') : String(v).trim();
        rawMap.set(k.trim(), { value: valStr, isSkuDynamic: true });
      }
    }

    // 3. Synchronize SKU-varying attributes (Color, Storage, Length, Wattage, Pack, Edition)
    const variantBadges = formatVariantBadges(selectedSku?.variantAttributes);
    for (const badge of variantBadges) {
      if (badge.canonicalKey === 'rom') {
        // Override any existing storage key or insert "Bộ nhớ trong"
        let matchedKey = 'Bộ nhớ trong';
        for (const existingKey of rawMap.keys()) {
          if (
            existingKey.toLowerCase().includes('bộ nhớ trong') ||
            existingKey.toLowerCase() === 'dung lượng lưu trữ'
          ) {
            matchedKey = existingKey;
            break;
          }
        }
        rawMap.set(matchedKey, { value: badge.value, isSkuDynamic: true });
      } else if (badge.canonicalKey === 'color') {
        rawMap.set('Màu sắc phiên bản', {
          value: badge.value,
          isSkuDynamic: true,
        });
      } else {
        rawMap.set(badge.label, { value: badge.value, isSkuDynamic: true });
      }
    }

    const rows: SpecRow[] = Array.from(rawMap.entries()).map(([key, meta]) => ({
      key,
      value: meta.value,
      isSkuDynamic: meta.isSkuDynamic,
    }));

    const groupOrder = isPhone ? PHONE_GROUP_ORDER : ACCESSORY_GROUP_ORDER;
    const byGroup = new Map<string, SpecRow[]>();
    for (const g of groupOrder) byGroup.set(g, []);

    for (const row of rows) {
      const gName = classifySpecGroup(row.key, isPhone);
      if (!byGroup.has(gName)) byGroup.set(gName, []);
      byGroup.get(gName)!.push(row);
    }

    const builtGroups: SpecGroup[] = Array.from(byGroup.entries())
      .filter(([, r]) => r.length > 0)
      .map(([title, r]) => ({ title, rows: r }));

    return { flatRows: rows, groups: builtGroups };
  }, [product.specifications, selectedSku, isPhone]);

  if (flatRows.length === 0) return null;

  const previewLimit = 9;
  const visibleRows = inlineExpanded
    ? flatRows
    : flatRows.slice(0, previewLimit);
  const hasMoreRows = flatRows.length > previewLimit;

  return (
    <>
      <section className="rounded-3xl border border-line bg-container overflow-hidden shadow-sm">
        <div className="px-5 py-4 bg-muted/60 border-b border-line flex items-center justify-between gap-2">
          <h2 className="m-0 text-subsection font-bold text-fg flex items-center gap-2">
            <Cpu className="w-4 h-4 text-accent-strong shrink-0" />
            <span>Thông số kỹ thuật</span>
          </h2>
          {selectedSku && (
            <span className="text-[11px] font-semibold px-2 py-0.5 rounded-lg bg-container border border-line text-fg-muted truncate max-w-[165px]">
              {selectedSku.name}
            </span>
          )}
        </div>

        <div className="divide-y divide-line text-caption">
          {visibleRows.map((row, index) => (
            <div
              key={row.key}
              className={`grid grid-cols-12 gap-3 px-5 py-3 items-start ${
                index % 2 === 0 ? 'bg-container' : 'bg-muted/25'
              }`}
            >
              <span className="col-span-5 text-fg-muted font-medium leading-snug">
                {row.key}
              </span>
              <span className="col-span-7 font-semibold text-fg text-right leading-snug break-words">
                {row.value}
                {row.isSkuDynamic && (
                  <span className="ml-1.5 inline-block px-1.5 py-0.2 rounded bg-accent-tint text-accent-strong text-[10px] font-bold align-middle">
                    Theo bản chọn
                  </span>
                )}
              </span>
            </div>
          ))}
        </div>

        <div className="p-4 border-t border-line bg-muted/20 flex flex-wrap items-center justify-center gap-2">
          {hasMoreRows && (
            <button
              type="button"
              onClick={() => setInlineExpanded((prev) => !prev)}
              className="inline-flex items-center gap-1.5 h-9 px-3.5 rounded-xl border border-line bg-container hover:bg-hover text-caption font-semibold text-fg cursor-pointer"
            >
              {inlineExpanded ? (
                <>
                  <span>Thu gọn bớt</span>
                  <ChevronUp className="w-3.5 h-3.5" />
                </>
              ) : (
                <>
                  <span>Xem thêm ({flatRows.length - previewLimit} mục)</span>
                  <ChevronDown className="w-3.5 h-3.5" />
                </>
              )}
            </button>
          )}

          <button
            type="button"
            onClick={() => setModalOpen(true)}
            className="inline-flex items-center gap-1.5 h-9 px-3.5 rounded-xl border border-accent-strong/30 bg-accent-tint/60 hover:bg-accent-tint text-caption font-bold text-accent-strong cursor-pointer"
          >
            <SlidersHorizontal className="w-3.5 h-3.5" />
            <span>Bảng thông số phân nhóm ({flatRows.length})</span>
          </button>
        </div>
      </section>

      {/* Detailed Grouped Specifications Modal */}
      <Modal
        isOpen={modalOpen}
        onClose={() => setModalOpen(false)}
        title={`Thông số kỹ thuật — ${product.name}`}
        subtitle={
          selectedSku
            ? `Đang đồng bộ theo phiên bản: ${selectedSku.name} (${selectedSku.skuCode})`
            : undefined
        }
        size="lg"
        footer={
          <Button variant="primary" onClick={() => setModalOpen(false)}>
            Đóng
          </Button>
        }
      >
        <div className="space-y-5">
          {groups.map((group) => (
            <div
              key={group.title}
              className="rounded-2xl border border-line overflow-hidden"
            >
              <div className="px-4 py-2.5 bg-muted/65 border-b border-line font-bold text-caption uppercase tracking-wider text-fg">
                {group.title}
              </div>
              <div className="divide-y divide-line text-caption">
                {group.rows.map((row, idx) => (
                  <div
                    key={row.key}
                    className={`grid grid-cols-12 gap-3 px-4 py-2.5 ${
                      idx % 2 === 0 ? 'bg-container' : 'bg-muted/20'
                    }`}
                  >
                    <span className="col-span-5 text-fg-muted font-medium">
                      {row.key}
                    </span>
                    <span className="col-span-7 font-semibold text-fg">
                      {row.value}
                    </span>
                  </div>
                ))}
              </div>
            </div>
          ))}
        </div>
      </Modal>
    </>
  );
};
