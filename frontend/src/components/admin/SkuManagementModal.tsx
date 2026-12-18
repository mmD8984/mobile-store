import React, { useEffect, useRef, useState } from 'react';
import {
  AlertCircle,
  ArrowDown,
  ArrowUp,
  Images,
  Layers,
  Plus,
  Save,
  Star,
  Trash2,
  Upload,
} from 'lucide-react';
import { Product } from '@/types/models';
import { adminService } from '@/services/adminService';
import { getApiErrorMessage } from '@/services/apiClient';
import { useUiStore } from '@/store/useUiStore';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/Input';
import { SkuManagementTable } from './SkuManagementTable';

interface SkuManagementModalProps {
  product: Product | null;
  onClose: () => void;
  onUpdated: () => void;
}

interface EditableGalleryImage {
  imageUrl: string;
  altText: string;
  colorLabel: string;
  sourcePageUrl: string;
  isPrimary: boolean;
}

export const SkuManagementModal: React.FC<SkuManagementModalProps> = ({
  product,
  onClose,
  onUpdated,
}) => {
  const showToast = useUiStore((s) => s.showToast);
  const fileRef = useRef<HTMLInputElement>(null);

  const [activeTab, setActiveTab] = useState<'SKUS' | 'GALLERY'>('SKUS');
  const [gallery, setGallery] = useState<EditableGalleryImage[]>([]);
  const [newImgUrl, setNewImgUrl] = useState('');
  const [newImgColor, setNewImgColor] = useState('');
  const [newImgSource, setNewImgSource] = useState('');
  const [uploading, setUploading] = useState(false);
  const [savingGallery, setSavingGallery] = useState(false);
  const [galleryError, setGalleryError] = useState<string | null>(null);

  useEffect(() => {
    if (!product) return;
    const initial = (product.images || []).map((im) => ({
      imageUrl: im.imageUrl,
      altText: im.altText || product.name,
      colorLabel: im.colorLabel || '',
      sourcePageUrl: im.sourcePageUrl || product.sourceUrl || '',
      isPrimary: Boolean(im.isPrimary),
    }));
    setGallery(initial);
    setNewImgSource(product.sourceUrl || '');
    setGalleryError(null);
  }, [product]);

  if (!product) return null;

  const handleUploadNewGalleryFile = async (
    e: React.ChangeEvent<HTMLInputElement>
  ) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    setUploading(true);
    try {
      const url = await adminService.uploadImage(file);
      setNewImgUrl(url);
      showToast('Đã tải tệp ảnh lên thành công.', 'success');
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    } finally {
      setUploading(false);
    }
  };

  const handleAppendImage = () => {
    const clean = newImgUrl.trim();
    if (!clean) return;
    if (gallery.some((g) => g.imageUrl === clean)) {
      setGalleryError('Hình ảnh này đã có trong thư viện của sản phẩm.');
      return;
    }
    setGalleryError(null);
    setGallery((prev) => [
      ...prev,
      {
        imageUrl: clean,
        altText: newImgColor.trim()
          ? `${product.name} - ${newImgColor.trim()}`
          : product.name,
        colorLabel: newImgColor.trim(),
        sourcePageUrl: newImgSource.trim(),
        isPrimary: prev.length === 0,
      },
    ]);
    setNewImgUrl('');
    setNewImgColor('');
  };

  const markPrimary = (idx: number) => {
    setGallery((prev) =>
      prev.map((item, i) => ({
        ...item,
        isPrimary: i === idx,
      }))
    );
  };

  const moveImage = (idx: number, dir: -1 | 1) => {
    const target = idx + dir;
    if (target < 0 || target >= gallery.length) return;
    setGallery((prev) => {
      const next = [...prev];
      const [picked] = next.splice(idx, 1);
      next.splice(target, 0, picked);
      return next;
    });
  };

  const removeImage = (idx: number) => {
    setGallery((prev) => {
      const next = prev.filter((_, i) => i !== idx);
      if (next.length > 0 && !next.some((it) => it.isPrimary)) {
        next[0] = { ...next[0], isPrimary: true };
      }
      return next;
    });
  };

  const handleSaveGallery = async () => {
    setSavingGallery(true);
    setGalleryError(null);
    try {
      await adminService.updateProductImages(
        product.id,
        gallery.map((g, idx) => ({
          imageUrl: g.imageUrl,
          altText: g.altText || product.name,
          colorLabel: g.colorLabel.trim() || null,
          sourcePageUrl: g.sourcePageUrl.trim() || null,
          displayOrder: idx,
          isPrimary: g.isPrimary,
        }))
      );
      showToast('Đã lưu thư viện hình ảnh sản phẩm.', 'success');
      onUpdated();
    } catch (err) {
      setGalleryError(getApiErrorMessage(err));
    } finally {
      setSavingGallery(false);
    }
  };

  return (
    <Modal
      isOpen={Boolean(product)}
      onClose={onClose}
      title={`Quản lý SKU & Hình ảnh — ${product.name}`}
      subtitle={`${product.skus.length} phiên bản SKU • ${product.images?.length || 0} hình ảnh`}
      size="xl"
      footer={
        <Button variant="outline" onClick={onClose}>
          Đóng
        </Button>
      }
    >
      <div className="space-y-4">
        {/* Mode Switch Tabs */}
        <div className="inline-flex items-center p-1 rounded-2xl bg-muted/60 border border-line gap-1">
          <button
            type="button"
            onClick={() => setActiveTab('SKUS')}
            className={`px-3.5 py-2 rounded-xl text-caption font-bold flex items-center gap-1.5 transition-colors cursor-pointer ${
              activeTab === 'SKUS'
                ? 'bg-container text-fg shadow-sm'
                : 'text-fg-muted hover:text-fg'
            }`}
          >
            <Layers className="w-4 h-4 text-accent-strong" />
            <span>Danh sách phiên bản SKU ({product.skus.length})</span>
          </button>

          <button
            type="button"
            onClick={() => setActiveTab('GALLERY')}
            className={`px-3.5 py-2 rounded-xl text-caption font-bold flex items-center gap-1.5 transition-colors cursor-pointer ${
              activeTab === 'GALLERY'
                ? 'bg-container text-fg shadow-sm'
                : 'text-fg-muted hover:text-fg'
            }`}
          >
            <Images className="w-4 h-4 text-accent-strong" />
            <span>Thư viện ảnh & Ảnh theo màu ({gallery.length})</span>
          </button>
        </div>

        {activeTab === 'SKUS' ? (
          <SkuManagementTable product={product} onUpdated={onUpdated} />
        ) : (
          <div className="space-y-4">
            {galleryError && (
              <div className="p-3 rounded-2xl bg-danger-tint border border-danger/30 text-danger text-caption flex items-start gap-2">
                <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
                <span>{galleryError}</span>
              </div>
            )}

            {gallery.length > 0 ? (
              <div className="rounded-2xl border border-line divide-y divide-line overflow-hidden">
                {gallery.map((img, idx) => (
                  <div
                    key={`${img.imageUrl}-${idx}`}
                    className="p-3 flex flex-col sm:flex-row sm:items-center justify-between gap-3 bg-container"
                  >
                    <div className="flex items-center gap-3 min-w-0 flex-1">
                      <img
                        src={img.imageUrl}
                        alt={img.altText}
                        className="w-14 h-14 rounded-xl border border-line bg-muted/30 p-1 object-contain shrink-0"
                      />
                      <div className="min-w-0 flex-1 space-y-1">
                        <div className="flex items-center gap-2 flex-wrap">
                          <span className="mono text-[11px] font-semibold text-fg-muted">
                            #{idx + 1}
                          </span>
                          {img.isPrimary && (
                            <span className="px-2 py-0.5 rounded-md bg-accent-tint text-accent-strong text-[11px] font-bold">
                              Ảnh đại diện chính
                            </span>
                          )}
                          <input
                            type="text"
                            value={img.colorLabel}
                            onChange={(e) =>
                              setGallery((prev) =>
                                prev.map((it, i) =>
                                  i === idx
                                    ? { ...it, colorLabel: e.target.value }
                                    : it
                                )
                              )
                            }
                            placeholder="Gán màu (VD: Xanh Dương) hoặc để trống cho ảnh góc chụp chung"
                            className="h-8 px-2.5 rounded-lg border border-line bg-muted/30 text-caption text-fg outline-none flex-1 min-w-[200px]"
                          />
                        </div>
                        <div className="mono text-[11px] text-fg-subtle truncate">
                          {img.imageUrl}
                        </div>
                      </div>
                    </div>

                    <div className="flex items-center gap-1 shrink-0">
                      {!img.isPrimary && (
                        <Button
                          variant="ghost"
                          size="sm"
                          onClick={() => markPrimary(idx)}
                          leftIcon={<Star className="w-3.5 h-3.5" />}
                        >
                          Đặt đại diện
                        </Button>
                      )}
                      <button
                        type="button"
                        disabled={idx === 0}
                        onClick={() => moveImage(idx, -1)}
                        className="w-8 h-8 rounded-lg border border-line hover:bg-hover disabled:opacity-35 flex items-center justify-center text-fg cursor-pointer"
                        title="Đưa lên trước"
                      >
                        <ArrowUp className="w-3.5 h-3.5" />
                      </button>
                      <button
                        type="button"
                        disabled={idx === gallery.length - 1}
                        onClick={() => moveImage(idx, 1)}
                        className="w-8 h-8 rounded-lg border border-line hover:bg-hover disabled:opacity-35 flex items-center justify-center text-fg cursor-pointer"
                        title="Đưa xuống sau"
                      >
                        <ArrowDown className="w-3.5 h-3.5" />
                      </button>
                      <button
                        type="button"
                        onClick={() => removeImage(idx)}
                        className="w-8 h-8 rounded-lg border border-line hover:bg-danger-tint text-fg-muted hover:text-danger flex items-center justify-center cursor-pointer"
                        title="Xóa ảnh"
                      >
                        <Trash2 className="w-3.5 h-3.5" />
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            ) : (
              <div className="p-6 rounded-2xl border border-dashed border-line text-center text-caption text-fg-muted">
                Sản phẩm này hiện chưa có hình ảnh thực tế. Vui lòng thêm đúng hình ảnh của đúng model bên dưới.
              </div>
            )}

            {/* Add New Image to Gallery */}
            <div className="p-4 rounded-2xl border border-line bg-muted/30 space-y-3">
              <div className="font-bold text-fg text-caption">
                Thêm ảnh góc chụp hoặc ảnh biến thể màu
              </div>
              <div className="flex items-center gap-2">
                <input
                  type="text"
                  value={newImgUrl}
                  onChange={(e) => setNewImgUrl(e.target.value)}
                  placeholder="Đường dẫn ảnh (/images/products/... hoặc tải tệp từ máy)"
                  className="flex-1 h-10 px-3.5 rounded-xl border border-line bg-container text-caption text-fg outline-none"
                />
                <input
                  ref={fileRef}
                  type="file"
                  accept="image/*"
                  className="hidden"
                  onChange={handleUploadNewGalleryFile}
                />
                <Button
                  variant="secondary"
                  size="sm"
                  isLoading={uploading}
                  onClick={() => fileRef.current?.click()}
                  leftIcon={<Upload className="w-3.5 h-3.5" />}
                >
                  Tải tệp
                </Button>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <Input
                  label="Màu sắc tương ứng (để trống nếu là ảnh chi tiết chung)"
                  value={newImgColor}
                  onChange={(e) => setNewImgColor(e.target.value)}
                  placeholder="Ví dụ: Xanh Dương, Đen, Titan Sa Mạc..."
                />
                <Input
                  label="URL trang nguồn đối chiếu (tùy chọn)"
                  value={newImgSource}
                  onChange={(e) => setNewImgSource(e.target.value)}
                  placeholder="https://..."
                />
              </div>

              <div className="flex items-center justify-between gap-2 pt-1">
                <Button
                  variant="secondary"
                  size="sm"
                  disabled={!newImgUrl.trim()}
                  onClick={handleAppendImage}
                  leftIcon={<Plus className="w-4 h-4" />}
                >
                  Đưa vào danh sách ảnh
                </Button>

                <Button
                  variant="primary"
                  isLoading={savingGallery}
                  onClick={handleSaveGallery}
                  leftIcon={<Save className="w-4 h-4" />}
                >
                  Lưu thư viện ảnh ({gallery.length})
                </Button>
              </div>
            </div>
          </div>
        )}
      </div>
    </Modal>
  );
};
