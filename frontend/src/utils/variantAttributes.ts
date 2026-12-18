import { ProductSku } from '@/types/models';

export interface VariantAttributeBadge {
  key: string;
  canonicalKey: string;
  label: string;
  value: string;
}

export interface VariantDimension {
  canonicalKey: string;
  label: string;
  values: string[];
}

const ATTRIBUTE_LABELS: Record<string, { label: string; order: number }> = {
  color: { label: 'Màu sắc', order: 1 },
  'màu sắc': { label: 'Màu sắc', order: 1 },
  mau_sac: { label: 'Màu sắc', order: 1 },
  rom: { label: 'Dung lượng', order: 2 },
  storage: { label: 'Dung lượng', order: 2 },
  capacity: { label: 'Dung lượng', order: 2 },
  'dung lượng': { label: 'Dung lượng', order: 2 },
  ram: { label: 'RAM', order: 3 },
  model: { label: 'Dòng máy tương thích', order: 4 },
  device: { label: 'Dòng máy tương thích', order: 4 },
  'dòng máy': { label: 'Dòng máy tương thích', order: 4 },
  wattage: { label: 'Công suất', order: 5 },
  power: { label: 'Công suất', order: 5 },
  'công suất': { label: 'Công suất', order: 5 },
  length: { label: 'Chiều dài cáp', order: 6 },
  'chiều dài': { label: 'Chiều dài cáp', order: 6 },
  connector: { label: 'Chuẩn kết nối', order: 7 },
  interface: { label: 'Chuẩn kết nối', order: 7 },
  pack: { label: 'Quy cách', order: 8 },
  edition: { label: 'Phiên bản', order: 9 },
  version: { label: 'Phiên bản', order: 9 },
  type: { label: 'Phân loại', order: 10 },
};

export function toCanonicalAttrKey(rawKey: string): string {
  const lower = rawKey.trim().toLowerCase();
  if (lower === 'màu sắc' || lower === 'mau_sac') return 'color';
  if (lower === 'storage' || lower === 'capacity' || lower === 'dung lượng') {
    return 'rom';
  }
  if (lower === 'dòng máy' || lower === 'device') return 'model';
  if (lower === 'công suất' || lower === 'power') return 'wattage';
  if (lower === 'chiều dài') return 'length';
  return lower;
}

export function getVariantAttrLabel(rawKey: string): string {
  const lower = rawKey.trim().toLowerCase();
  if (ATTRIBUTE_LABELS[lower]) {
    return ATTRIBUTE_LABELS[lower].label;
  }
  const canonical = toCanonicalAttrKey(rawKey);
  if (ATTRIBUTE_LABELS[canonical]) {
    return ATTRIBUTE_LABELS[canonical].label;
  }
  return rawKey;
}

function getAttrOrder(canonicalKey: string): number {
  return ATTRIBUTE_LABELS[canonicalKey]?.order ?? 50;
}

export function normalizeAttrValue(value: unknown): string {
  if (value === null || value === undefined) return '';
  return String(value).trim().replace(/\s+/g, ' ');
}

export function sameAttrValue(a?: string | null, b?: string | null): boolean {
  if (!a || !b) return false;
  return normalizeAttrValue(a).toLowerCase() === normalizeAttrValue(b).toLowerCase();
}

export function getSkuAttrValue(sku: ProductSku, canonicalKey: string): string {
  const attrs = sku.variantAttributes || {};
  for (const [k, v] of Object.entries(attrs)) {
    if (toCanonicalAttrKey(k) === canonicalKey) {
      return normalizeAttrValue(v);
    }
  }
  return '';
}

export function getSkuColor(sku?: ProductSku | null): string {
  if (!sku) return '';
  return getSkuAttrValue(sku, 'color');
}

function parseStorageRank(val: string): number {
  const m = val.trim().toUpperCase().match(/^(\d+(?:\.\d+)?)\s*(TB|GB|MB)$/);
  if (!m) return Number.MAX_SAFE_INTEGER;
  const num = parseFloat(m[1]);
  const unit = m[2];
  if (unit === 'TB') return num * 1024 * 1024;
  if (unit === 'GB') return num * 1024;
  return num;
}

export function extractSelectableDimensions(skus: ProductSku[]): VariantDimension[] {
  const activeSkus = skus.filter((s) => s.isActive !== false);
  const targetSkus = activeSkus.length > 0 ? activeSkus : skus;

  const valuesByCanonical = new Map<string, string[]>();
  for (const sku of targetSkus) {
    const attrs = sku.variantAttributes || {};
    for (const [rawKey, rawVal] of Object.entries(attrs)) {
      const val = normalizeAttrValue(rawVal);
      if (!val) continue;
      const cKey = toCanonicalAttrKey(rawKey);
      if (!valuesByCanonical.has(cKey)) {
        valuesByCanonical.set(cKey, []);
      }
      const list = valuesByCanonical.get(cKey)!;
      if (!list.some((existing) => sameAttrValue(existing, val))) {
        list.push(val);
      }
    }
  }

  const allEntries = Array.from(valuesByCanonical.entries());
  // Hide fixed technical sub-attributes (such as invariant RAM when color/rom already vary)
  const varyingEntries = allEntries.filter(([, vals]) => vals.length > 1);
  const chosenEntries =
    varyingEntries.length > 0
      ? allEntries.filter(
          ([key, vals]) => vals.length > 1 || key === 'color' || key === 'rom'
        )
      : allEntries;

  return chosenEntries
    .sort(([a], [b]) => getAttrOrder(a) - getAttrOrder(b))
    .map(([canonicalKey, values]) => {
      const sortedValues =
        canonicalKey === 'rom' || canonicalKey === 'ram'
          ? [...values].sort((x, y) => parseStorageRank(x) - parseStorageRank(y))
          : values;
      return {
        canonicalKey,
        label: getVariantAttrLabel(canonicalKey),
        values: sortedValues,
      };
    });
}

export function resolveMatchingSku(
  skus: ProductSku[],
  dimensions: VariantDimension[],
  selectedAttrs: Record<string, string>
): ProductSku | null {
  const activeSkus = skus.filter((s) => s.isActive !== false);
  if (activeSkus.length === 0) return null;
  if (dimensions.length === 0) return activeSkus[0];

  return (
    activeSkus.find((sku) =>
      dimensions.every((dim) => {
        const targetVal = selectedAttrs[dim.canonicalKey];
        if (!targetVal) return true;
        const skuVal = getSkuAttrValue(sku, dim.canonicalKey);
        return sameAttrValue(skuVal, targetVal);
      })
    ) || null
  );
}

export function formatVariantBadges(
  attrs?: Record<string, string | number | boolean> | null
): VariantAttributeBadge[] {
  if (!attrs) return [];
  const seen = new Set<string>();
  const badges: VariantAttributeBadge[] = [];

  for (const [rawKey, rawVal] of Object.entries(attrs)) {
    const val = normalizeAttrValue(rawVal);
    if (!val) continue;
    const canonicalKey = toCanonicalAttrKey(rawKey);
    if (seen.has(canonicalKey)) continue;
    seen.add(canonicalKey);
    badges.push({
      key: rawKey,
      canonicalKey,
      label: getVariantAttrLabel(rawKey),
      value: val,
    });
  }

  return badges.sort(
    (a, b) => getAttrOrder(a.canonicalKey) - getAttrOrder(b.canonicalKey)
  );
}
