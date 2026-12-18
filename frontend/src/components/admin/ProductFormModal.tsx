import React, { useEffect, useRef, useState } from 'react';
import { AlertCircle, Upload } from 'lucide-react';
import { Brand, Category, Product } from '@/types/models';
import { ProductType } from '@/types/enums';
import { adminService } from '@/services/adminService';
import { getApiErrorMessage } from '@/services/apiClient';
import { useUiStore } from '@/store/useUiStore';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { Input, Select, Textarea } from '@/components/ui/Input';

interface ProductFormModalProps {
  isOpen: boolean;
  editingProduct: Product | null;
  categories: Category[];
  brands: Brand[];
  isBusy: boolean;
  error: string | null;
  onClose: () => void;
  onSubmit: (payload: any) => Promise<boolean>;
}

export const ProductFormModal: React.FC<ProductFormModalProps> = ({
  isOpen,
  editingProduct,
  categories,
  brands,
  isBusy,
  error,
  onClose,
  onSubmit,
}) => {
  const showToast = useUiStore((s) => s.showToast);
  const fileRef = useRef<HTMLInputElement>(null);

  const [name, setName] = useState('');
  const [productType, setProductType] = useState<ProductType>('PHONE');
  const [requiresSerial, setRequiresSerial] = useState(true);
  const [categoryId, setCategoryId] = useState<number>(categories[0]?.id || 0);
  const [brandId, setBrandId] = useState<number>(brands[0]?.id || 0);
  const [warrantyMonths, setWarrantyMonths] = useState(12);
  const [vatRate, setVatRate] = useState(10);
  const [shortDescription, setShortDescription] = useState('');
  const [highlightsText, setHighlightsText] = useState('');
  const [description, setDescription] = useState('');
  const [thumbnailUrl, setThumbnailUrl] = useState('');
  const [sourceUrl, setSourceUrl] = useState('');
  const [uploading, setUploading] = useState(false);

  // Initial SKU when creating a new parent product
  const [skuCode, setSkuCode] = useState('');
  const [skuColor, setSkuColor] = useState('Đen');
  const [skuRom, setSkuRom] = useState('256GB');
  const [skuExtraLabel, setSkuExtraLabel] = useState('');
  const [listPrice, setListPrice] = useState(22990000);
  const [salePrice, setSalePrice] = useState(20990000);

  useEffect(() => {
    if (editingProduct) {
      setName(editingProduct.name);
      setProductType(editingProduct.productType);
      setRequiresSerial(
        editingProduct.productType === 'PHONE'
          ? true
          : editingProduct.requiresSerial
      );
      setCategoryId(editingProduct.categoryId);
      setBrandId(editingProduct.brandId);
      setWarrantyMonths(editingProduct.warrantyMonths);
      setVatRate(editingProduct.vatRate ?? 10);
      setShortDescription(editingProduct.shortDescription || '');
      setHighlightsText((editingProduct.highlights || []).join('\n'));
      setDescription(editingProduct.description || '');
      setThumbnailUrl(editingProduct.thumbnailUrl || '');
      setSourceUrl(editingProduct.sourceUrl || '');
    } else {
      setName('');
      setProductType('PHONE');
      setRequiresSerial(true);
      setCategoryId(categories[0]?.id || 0);
      setBrandId(brands[0]?.id || 0);
      setWarrantyMonths(12);
      setVatRate(10);
      setShortDescription('');
      setHighlightsText('');
      setDescription('');
      setThumbnailUrl('');
      setSourceUrl('');
      setSkuCode('');
      setSkuColor('Đen');
      setSkuRom('256GB');
      setSkuExtraLabel('');
      setListPrice(22990000);
      setSalePrice(20990000);
    }
  }, [editingProduct, categories, brands, isOpen]);

  useEffect(() => {
    if (productType === 'PHONE') {
      setRequiresSerial(true);
    }
  }, [productType]);

  const handleUploadImage = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    setUploading(true);
    try {
      const url = await adminService.uploadImage(file);
      setThumbnailUrl(url);
      showToast('Đã tải ảnh đại diện sản phẩm lên thành công.', 'success');
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    } finally {
      setUploading(false);
    }
  };

  const handleSave = async () => {
    if (!name.trim()) return;
    const cleanThumb = thumbnailUrl.trim() || null;

    const parsedHighlights = highlightsText
      .split(/\r?\n/)
      .map((line) => line.replace(/^[-*•]\s+/, '').trim())
      .filter(Boolean);

    const basePayload = {
      categoryId,
      brandId,
      name: name.trim(),
      productType,
      requiresSerial: productType === 'PHONE' ? true : requiresSerial,
      warrantyMonths,
      vatRate,
      shortDescription: shortDescription.trim(),
      highlights: parsedHighlights,
      description: description.trim() || null,
      thumbnailUrl: cleanThumb,
      sourceUrl: sourceUrl.trim() || null,
      isActive: editingProduct ? editingProduct.isActive ?? true : true,
    };

    if (editingProduct) {
      const ok = await onSubmit(basePayload);
      if (ok) onClose();
      return;
    }

    const variantAttributes: Record<string, string> = {};
    if (skuColor.trim()) variantAttributes.color = skuColor.trim();
    if (productType === 'PHONE' && skuRom.trim()) {
      variantAttributes.rom = skuRom.trim();
    } else if (productType !== 'PHONE' && skuExtraLabel.trim()) {
      variantAttributes.edition = skuExtraLabel.trim();
    }

    const generatedSkuName =
      productType === 'PHONE'
        ? `${skuRom.trim()} - ${skuColor.trim()}`
        : [skuExtraLabel.trim(), skuColor.trim()].filter(Boolean).join(' - ') ||
          'Tiêu chuẩn';

    const createPayload = {
      ...basePayload,
      galleryImages: cleanThumb
        ? [
            {
              imageUrl: cleanThumb,
              altText: name.trim(),
              colorLabel: skuColor.trim() || null,
              sourcePageUrl: sourceUrl.trim() || null,
              displayOrder: 0,
              isPrimary: true,
            },
          ]
        : [],
      skus: [
        {
          skuCode: skuCode.trim().toUpperCase(),
          name: generatedSkuName,
          variantAttributes,
          listPrice,
          salePrice,
          weightGrams: productType === 'PHONE' ? 200 : 100,
          thumbnailUrl: cleanThumb,
          isActive: true,
        },
      ],
    };

    const ok = await onSubmit(createPayload);
    if (ok) onClose();
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title={editingProduct ? 'Cập nhật sản phẩm cha' : 'Thêm sản phẩm cha mới'}
      size="lg"
      footer={
        <>
          <Button variant="outline" onClick={onClose} disabled={isBusy}>
            Hủy
          </Button>
          <Button
            variant="primary"
            isLoading={isBusy}
            disabled={!name.trim() || (!editingProduct && !skuCode.trim())}
            onClick={handleSave}
          >
            Lưu sản phẩm
          </Button>
        </>
      }
    >
      <div className="space-y-4">
        {error && (
          <div className="p-3 rounded-2xl bg-danger-tint border border-danger/30 text-danger flex items-start gap-2">
            <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
            <span>{error}</span>
          </div>
        )}

        <Input
          label="Tên dòng sản phẩm (Sản phẩm cha)"
          required
          value={name}
          onChange={(e) => setName(e.target.value)}
          placeholder="Ví dụ: iPhone 15 Chính hãng VN/A"
        />

        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <Select
            label="Nhóm hàng hóa"
            value={productType}
            onChange={(e) => setProductType(e.target.value as ProductType)}
          >
            <option value="PHONE">Điện thoại</option>
            <option value="ACCESSORY">Phụ kiện</option>
            <option value="COMPONENT">Linh kiện</option>
          </Select>

          <Select
            label="Danh mục"
            value={categoryId}
            onChange={(e) => setCategoryId(Number(e.target.value))}
          >
            {categories.map((c) => (
              <option key={c.id} value={c.id}>
                {c.name}
              </option>
            ))}
          </Select>

          <Select
            label="Thương hiệu"
            value={brandId}
            onChange={(e) => setBrandId(Number(e.target.value))}
          >
            {brands.map((b) => (
              <option key={b.id} value={b.id}>
                {b.name}
              </option>
            ))}
          </Select>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 items-end">
          <Input
            label="Bảo hành (tháng)"
            type="number"
            min={0}
            value={warrantyMonths}
            onChange={(e) => setWarrantyMonths(Number(e.target.value) || 0)}
          />
          <Input
            label="Thuế VAT (%)"
            type="number"
            min={0}
            max={20}
            value={vatRate}
            onChange={(e) => setVatRate(Number(e.target.value) || 0)}
          />
          <label className="h-10 px-3 rounded-xl border border-line bg-muted/40 flex items-center gap-2 font-medium text-fg cursor-pointer">
            <input
              type="checkbox"
              checked={productType === 'PHONE' ? true : requiresSerial}
              disabled={productType === 'PHONE'}
              onChange={(e) => setRequiresSerial(e.target.checked)}
              className="w-4 h-4 rounded accent-emerald-600"
            />
            <span>Quản lý theo IMEI</span>
          </label>
        </div>

        {/* Representative Image Upload (No fake stock image fallback) */}
        <div className="space-y-1.5">
          <label className="block text-caption font-semibold text-fg">
            Ảnh đại diện sản phẩm (đúng mẫu thực tế; để trống nếu chưa có ảnh xác thực)
          </label>
          <div className="flex items-center gap-2">
            <input
              type="text"
              value={thumbnailUrl}
              onChange={(e) => setThumbnailUrl(e.target.value)}
              placeholder="/images/products/... hoặc tải tệp ảnh từ máy tính"
              className="flex-1 h-10 px-3.5 rounded-xl border border-line bg-muted/40 focus:bg-container text-caption text-fg outline-none"
            />
            <input
              ref={fileRef}
              type="file"
              accept="image/*"
              className="hidden"
              onChange={handleUploadImage}
            />
            <Button
              variant="secondary"
              isLoading={uploading}
              onClick={() => fileRef.current?.click()}
              leftIcon={<Upload className="w-4 h-4" />}
            >
              Tải ảnh
            </Button>
          </div>
        </div>

        <Input
          label="URL trang nguồn đối chiếu thông tin & hình ảnh (tùy chọn)"
          value={sourceUrl}
          onChange={(e) => setSourceUrl(e.target.value)}
          placeholder="https://..."
        />

        <Textarea
          label="Mô tả ngắn (giới thiệu tóm tắt & nhu cầu sử dụng)"
          rows={2}
          value={shortDescription}
          onChange={(e) => setShortDescription(e.target.value)}
          placeholder="Giới thiệu súc tích điểm mạnh và đối tượng phù hợp..."
        />

        <Textarea
          label="Đặc điểm nổi bật (mỗi dòng 1 ý cụ thể)"
          rows={4}
          value={highlightsText}
          onChange={(e) => setHighlightsText(e.target.value)}
          placeholder="Màn hình OLED 120Hz: Hiển thị sắc nét, cuộn chạm mượt mà&#10;Pin 5000mAh kèm sạc nhanh: Đáp ứng trọn ngày làm việc..."
        />

        <Textarea
          label="Bài viết mô tả chi tiết sản phẩm (hỗ trợ tiêu đề ### và danh sách - )"
          rows={5}
          value={description}
          onChange={(e) => setDescription(e.target.value)}
          placeholder="### Thiết kế và hoàn thiện&#10;Nội dung chi tiết từng mục..."
        />

        {!editingProduct && (
          <div className="p-4 rounded-2xl border border-line bg-muted/30 space-y-3">
            <div className="font-bold text-fg">
              Phiên bản SKU mở bán đầu tiên
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
              <Input
                label="Mã SKU"
                required
                value={skuCode}
                onChange={(e) => setSkuCode(e.target.value)}
                placeholder="Ví dụ: IP15-256-BLUE"
              />
              <Input
                label="Màu sắc"
                value={skuColor}
                onChange={(e) => setSkuColor(e.target.value)}
                placeholder="Xanh Dương, Đen..."
              />
              {productType === 'PHONE' ? (
                <Select
                  label="Dung lượng"
                  value={skuRom}
                  onChange={(e) => setSkuRom(e.target.value)}
                >
                  <option value="64GB">64GB</option>
                  <option value="128GB">128GB</option>
                  <option value="256GB">256GB</option>
                  <option value="512GB">512GB</option>
                  <option value="1TB">1TB</option>
                </Select>
              ) : (
                <Input
                  label="Quy cách / Chiều dài / Công suất"
                  value={skuExtraLabel}
                  onChange={(e) => setSkuExtraLabel(e.target.value)}
                  placeholder="Ví dụ: 1m, 30W..."
                />
              )}
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <Input
                label="Giá niêm yết (₫)"
                type="number"
                min={0}
                step={100000}
                value={listPrice}
                onChange={(e) => setListPrice(Number(e.target.value) || 0)}
              />
              <Input
                label="Giá bán thực tế (₫)"
                type="number"
                min={0}
                step={100000}
                value={salePrice}
                onChange={(e) => setSalePrice(Number(e.target.value) || 0)}
              />
            </div>
          </div>
        )}
      </div>
    </Modal>
  );
};
