import React, { useRef, useState } from 'react';
import {
  AlertCircle,
  Edit3,
  Eye,
  EyeOff,
  ImageOff,
  Plus,
  Save,
  Upload,
  X,
} from 'lucide-react';
import { Product, ProductSku } from '@/types/models';
import { adminService } from '@/services/adminService';
import { getApiErrorMessage } from '@/services/apiClient';
import { useUiStore } from '@/store/useUiStore';
import { Button } from '@/components/ui/Button';
import { Input, Select } from '@/components/ui/Input';
import { Badge } from '@/components/ui/Badge';
import { formatCurrencyVnd } from '@/utils/formatters';
import {
  formatVariantBadges,
  getSkuAttrValue,
  sameAttrValue,
} from '@/utils/variantAttributes';

export interface SkuManagementTableProps {
  product: Product;
  onUpdated: () => void;
}

const ACCESSORY_ATTR_KEYS = [
  { key: '', label: 'Không dùng thuộc tính phụ' },
  { key: 'length', label: 'Chiều dài cáp (1m, 1.2m, 2m...)' },
  { key: 'wattage', label: 'Công suất (20W, 30W, 65W...)' },
  { key: 'model', label: 'Dòng máy tương thích' },
  { key: 'pack', label: 'Quy cách đóng gói (Hộp 2 miếng...)' },
  { key: 'edition', label: 'Phiên bản / Dung lượng pin' },
];

export const SkuManagementTable: React.FC<SkuManagementTableProps> = ({
  product,
  onUpdated,
}) => {
  const showToast = useUiStore((s) => s.showToast);
  const fileRef = useRef<HTMLInputElement>(null);
  const isPhone = product.productType === 'PHONE';

  const [editingSkuId, setEditingSkuId] = useState<number | null>(null);
  const [skuCode, setSkuCode] = useState('');
  const [skuName, setSkuName] = useState('');
  const [colorVal, setColorVal] = useState('');
  const [romVal, setRomVal] = useState('256GB');
  const [extraAttrKey, setExtraAttrKey] = useState('');
  const [extraAttrVal, setExtraAttrVal] = useState('');
  const [listPrice, setListPrice] = useState<number>(
    isPhone ? 22990000 : 490000
  );
  const [salePrice, setSalePrice] = useState<number>(
    isPhone ? 19990000 : 390000
  );
  const [weightGrams, setWeightGrams] = useState<number>(isPhone ? 200 : 100);
  const [thumbnailUrl, setThumbnailUrl] = useState('');
  const [uploading, setUploading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const resetForm = () => {
    setEditingSkuId(null);
    setSkuCode('');
    setSkuName('');
    setColorVal('');
    setRomVal(isPhone ? '256GB' : '');
    setExtraAttrKey('');
    setExtraAttrVal('');
    setListPrice(isPhone ? 22990000 : 490000);
    setSalePrice(isPhone ? 19990000 : 390000);
    setWeightGrams(isPhone ? 200 : 100);
    setThumbnailUrl('');
    setError(null);
  };

  const startEditSku = (sku: ProductSku) => {
    setEditingSkuId(sku.id);
    setSkuCode(sku.skuCode);
    setSkuName(sku.name);
    setColorVal(getSkuAttrValue(sku, 'color'));
    setRomVal(getSkuAttrValue(sku, 'rom'));

    let foundKey = '';
    let foundVal = '';
    for (const opt of ACCESSORY_ATTR_KEYS) {
      if (!opt.key) continue;
      const v = getSkuAttrValue(sku, opt.key);
      if (v) {
        foundKey = opt.key;
        foundVal = v;
        break;
      }
    }
    setExtraAttrKey(foundKey);
    setExtraAttrVal(foundVal);
    setListPrice(sku.listPrice);
    setSalePrice(sku.salePrice);
    setWeightGrams(sku.weightGrams || 200);
    setThumbnailUrl(sku.thumbnailUrl || '');
    setError(null);
  };

  const handleUploadSkuThumb = async (
    e: React.ChangeEvent<HTMLInputElement>
  ) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    setUploading(true);
    try {
      const url = await adminService.uploadImage(file);
      setThumbnailUrl(url);
      showToast('Đã tải ảnh phiên bản lên thành công.', 'success');
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    } finally {
      setUploading(false);
    }
  };

  const buildVariantAttributes = (): Record<string, string> => {
    const attrs: Record<string, string> = {};
    if (colorVal.trim()) {
      attrs.color = colorVal.trim();
    }
    if (isPhone && romVal.trim()) {
      attrs.rom = romVal.trim();
    }
    if (!isPhone && extraAttrKey && extraAttrVal.trim()) {
      attrs[extraAttrKey] = extraAttrVal.trim();
    }
    return attrs;
  };

  const autoGenerateSkuName = () => {
    const parts: string[] = [];
    if (isPhone && romVal.trim()) parts.push(romVal.trim());
    if (!isPhone && extraAttrVal.trim()) parts.push(extraAttrVal.trim());
    if (colorVal.trim()) parts.push(colorVal.trim());
    return parts.join(' - ');
  };

  const handleSubmitSku = async () => {
    const cleanCode = skuCode.trim().toUpperCase();
    const finalName = skuName.trim() || autoGenerateSkuName();
    if (!cleanCode || !finalName) {
      setError('Vui lòng nhập đầy đủ mã SKU và tên phiên bản.');
      return;
    }
    if (salePrice > listPrice) {
      setError('Giá bán thực tế không được lớn hơn giá niêm yết.');
      return;
    }

    const variantAttributes = buildVariantAttributes();
    if (isPhone && (!variantAttributes.color || !variantAttributes.rom)) {
      setError('Điện thoại cần khai báo rõ Màu sắc và Dung lượng cho từng SKU.');
      return;
    }

    // Resolve color-matched image automatically if admin leaves SKU thumbnail blank
    let resolvedThumb = thumbnailUrl.trim();
    if (!resolvedThumb && variantAttributes.color && product.images) {
      const matchedImg = product.images.find((im) =>
        sameAttrValue(im.colorLabel, variantAttributes.color)
      );
      if (matchedImg?.imageUrl) {
        resolvedThumb = matchedImg.imageUrl;
      }
    }

    const payload = {
      skuCode: cleanCode,
      name: finalName,
      variantAttributes,
      listPrice,
      salePrice,
      weightGrams: Math.max(1, weightGrams || 200),
      thumbnailUrl: resolvedThumb || product.thumbnailUrl || null,
      isActive: true,
    };

    setBusy(true);
    setError(null);
    try {
      if (editingSkuId) {
        await adminService.updateSku(editingSkuId, payload);
        showToast('Đã cập nhật thông tin phiên bản SKU.', 'success');
      } else {
        await adminService.createSku(product.id, payload);
        showToast('Đã thêm phiên bản SKU mới cho sản phẩm.', 'success');
      }
      resetForm();
      onUpdated();
    } catch (err) {
      setError(getApiErrorMessage(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="space-y-4">
      {error && (
        <div className="p-3 rounded-2xl bg-danger-tint border border-danger/30 text-danger text-caption flex items-start gap-2">
          <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
          <span>{error}</span>
        </div>
      )}

      {/* Existing SKUs Table */}
      <div className="rounded-2xl border border-line overflow-x-auto">
        <table className="w-full text-left border-collapse text-caption">
          <thead>
            <tr className="bg-muted/60 border-b border-line text-fg-muted">
              <th className="py-2.5 px-3 font-semibold">Phiên bản / Mã SKU</th>
              <th className="py-2.5 px-3 font-semibold">Thuộc tính</th>
              <th className="py-2.5 px-3 font-semibold text-right">Giá bán</th>
              <th className="py-2.5 px-3 font-semibold text-center">Tồn khả dụng</th>
              <th className="py-2.5 px-3 font-semibold text-center">Trạng thái</th>
              <th className="py-2.5 px-3 font-semibold text-right">Thao tác</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-line">
            {product.skus.map((sku) => {
              const badges = formatVariantBadges(sku.variantAttributes);
              return (
                <tr
                  key={sku.id}
                  className={
                    editingSkuId === sku.id ? 'bg-accent-tint/30' : 'bg-container'
                  }
                >
                  <td className="py-2.5 px-3">
                    <div className="flex items-center gap-2.5">
                      {sku.thumbnailUrl ? (
                        <img
                          src={sku.thumbnailUrl}
                          alt={sku.name}
                          className="w-10 h-10 rounded-lg border border-line bg-muted/30 p-0.5 object-contain shrink-0"
                        />
                      ) : (
                        <div className="w-10 h-10 rounded-lg border border-line bg-muted/30 flex items-center justify-center text-fg-subtle shrink-0">
                          <ImageOff className="w-4 h-4" />
                        </div>
                      )}
                      <div className="min-w-0">
                        <div className="font-bold text-fg truncate">
                          {sku.name}
                        </div>
                        <div className="mono text-[11px] text-fg-muted">
                          {sku.skuCode}
                        </div>
                      </div>
                    </div>
                  </td>

                  <td className="py-2.5 px-3">
                    <div className="flex flex-wrap gap-1">
                      {badges.length > 0 ? (
                        badges.map((b) => (
                          <span
                            key={b.canonicalKey}
                            className="px-2 py-0.5 rounded-md bg-muted border border-line text-[11px] text-fg"
                          >
                            <span className="text-fg-muted">{b.label}:</span>{' '}
                            <strong>{b.value}</strong>
                          </span>
                        ))
                      ) : (
                        <span className="text-fg-subtle text-[11px]">Mặc định</span>
                      )}
                    </div>
                  </td>

                  <td className="py-2.5 px-3 text-right">
                    <div className="mono font-bold text-danger">
                      {formatCurrencyVnd(sku.salePrice)}
                    </div>
                    {sku.listPrice > sku.salePrice && (
                      <div className="mono text-[11px] text-fg-subtle line-through">
                        {formatCurrencyVnd(sku.listPrice)}
                      </div>
                    )}
                  </td>

                  <td className="py-2.5 px-3 text-center">
                    <span
                      className={`mono font-bold ${
                        (sku.availableQuantity ?? 0) > 0
                          ? 'text-success'
                          : 'text-fg-subtle'
                      }`}
                    >
                      {sku.availableQuantity ?? 0}
                    </span>
                  </td>

                  <td className="py-2.5 px-3 text-center">
                    {sku.isActive !== false ? (
                      <Badge tone="success">Đang bán</Badge>
                    ) : (
                      <Badge tone="neutral">Tạm ẩn</Badge>
                    )}
                  </td>

                  <td className="py-2.5 px-3 text-right">
                    <div className="inline-flex items-center justify-end gap-1">
                      <Button
                        variant="secondary"
                        size="sm"
                        onClick={() => startEditSku(sku)}
                        leftIcon={<Edit3 className="w-3.5 h-3.5" />}
                      >
                        Sửa
                      </Button>
                      <Button
                        variant="ghost"
                        size="sm"
                        onClick={async () => {
                          try {
                            await adminService.toggleSkuVisibility(
                              sku.id,
                              sku.isActive === false
                            );
                            showToast(
                              'Đã cập nhật trạng thái phiên bản.',
                              'info'
                            );
                            onUpdated();
                          } catch (err) {
                            showToast(getApiErrorMessage(err), 'warning');
                          }
                        }}
                        leftIcon={
                          sku.isActive !== false ? (
                            <EyeOff className="w-3.5 h-3.5" />
                          ) : (
                            <Eye className="w-3.5 h-3.5" />
                          )
                        }
                      >
                        {sku.isActive !== false ? 'Ẩn' : 'Mở'}
                      </Button>
                    </div>
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>

      {/* Add / Edit SKU Form */}
      <div className="p-4 rounded-2xl border border-line bg-muted/30 space-y-3.5">
        <div className="flex items-center justify-between gap-2">
          <div className="font-bold text-fg">
            {editingSkuId
              ? 'Chỉnh sửa phiên bản SKU'
              : 'Thêm phiên bản SKU mới'}
          </div>
          {editingSkuId && (
            <Button
              variant="ghost"
              size="sm"
              onClick={resetForm}
              leftIcon={<X className="w-3.5 h-3.5" />}
            >
              Hủy sửa
            </Button>
          )}
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <Input
            label="Mã SKU (duy nhất)"
            required
            value={skuCode}
            onChange={(e) => setSkuCode(e.target.value)}
            placeholder={
              isPhone ? 'Ví dụ: IP15-256-BLUE' : 'Ví dụ: ACC-ANKER-30W-BLK'
            }
          />
          <Input
            label="Tên hiển thị phiên bản"
            required
            value={skuName}
            onChange={(e) => setSkuName(e.target.value)}
            placeholder={
              autoGenerateSkuName() ||
              (isPhone ? '256GB - Xanh Dương' : '30W - Đen')
            }
          />
        </div>

        {isPhone ? (
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Input
              label="Màu sắc"
              required
              value={colorVal}
              onChange={(e) => setColorVal(e.target.value)}
              placeholder="Ví dụ: Xanh Dương, Đen, Hồng..."
            />
            <Select
              label="Dung lượng bộ nhớ"
              value={romVal}
              onChange={(e) => setRomVal(e.target.value)}
            >
              <option value="64GB">64GB</option>
              <option value="128GB">128GB</option>
              <option value="256GB">256GB</option>
              <option value="512GB">512GB</option>
              <option value="1TB">1TB</option>
            </Select>
          </div>
        ) : (
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <Input
              label="Màu sắc (nếu có)"
              value={colorVal}
              onChange={(e) => setColorVal(e.target.value)}
              placeholder="Ví dụ: Đen, Trắng, Trong Suốt..."
            />
            <Select
              label="Loại thuộc tính phụ"
              value={extraAttrKey}
              onChange={(e) => setExtraAttrKey(e.target.value)}
            >
              {ACCESSORY_ATTR_KEYS.map((opt) => (
                <option key={opt.key} value={opt.key}>
                  {opt.label}
                </option>
              ))}
            </Select>
            <Input
              label="Giá trị thuộc tính phụ"
              disabled={!extraAttrKey}
              value={extraAttrVal}
              onChange={(e) => setExtraAttrVal(e.target.value)}
              placeholder="Ví dụ: 1.2m, 30W, iPhone 16 Pro..."
            />
          </div>
        )}

        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <Input
            label="Giá niêm yết (₫)"
            type="number"
            min={0}
            step={10000}
            value={listPrice}
            onChange={(e) => setListPrice(Number(e.target.value) || 0)}
          />
          <Input
            label="Giá bán thực tế (₫)"
            type="number"
            min={0}
            step={10000}
            value={salePrice}
            onChange={(e) => setSalePrice(Number(e.target.value) || 0)}
          />
          <Input
            label="Khối lượng (gram)"
            type="number"
            min={1}
            value={weightGrams}
            onChange={(e) => setWeightGrams(Number(e.target.value) || 100)}
          />
        </div>

        <div className="space-y-1.5">
          <label className="block text-caption font-semibold text-fg">
            Ảnh đại diện phiên bản (để trống sẽ tự lấy ảnh theo màu từ thư viện sản phẩm)
          </label>
          <div className="flex items-center gap-2">
            <input
              type="text"
              value={thumbnailUrl}
              onChange={(e) => setThumbnailUrl(e.target.value)}
              placeholder="/images/products/... hoặc tải ảnh lên"
              className="flex-1 h-10 px-3.5 rounded-xl border border-line bg-container text-caption text-fg outline-none"
            />
            <input
              ref={fileRef}
              type="file"
              accept="image/*"
              className="hidden"
              onChange={handleUploadSkuThumb}
            />
            <Button
              variant="secondary"
              size="sm"
              isLoading={uploading}
              onClick={() => fileRef.current?.click()}
              leftIcon={<Upload className="w-3.5 h-3.5" />}
            >
              Tải ảnh
            </Button>
          </div>
        </div>

        <div className="flex items-center justify-between gap-2 pt-1">
          <span className="text-[11.5px] text-fg-subtle">
            Lưu ý: Số lượng tồn kho được cập nhật qua nghiệp vụ Nhập kho để bảo đảm đối soát.
          </span>
          <Button
            variant="primary"
            isLoading={busy}
            disabled={!skuCode.trim()}
            onClick={handleSubmitSku}
            leftIcon={
              editingSkuId ? (
                <Save className="w-4 h-4" />
              ) : (
                <Plus className="w-4 h-4" />
              )
            }
          >
            {editingSkuId ? 'Lưu cập nhật SKU' : 'Thêm phiên bản'}
          </Button>
        </div>
      </div>
    </div>
  );
};
