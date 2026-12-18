import React, { useEffect, useState } from 'react';
import { AlertCircle } from 'lucide-react';
import { Brand } from '@/types/models';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { Input, Textarea } from '@/components/ui/Input';

interface BrandFormModalProps {
  isOpen: boolean;
  editingBrand: Brand | null;
  isBusy: boolean;
  error: string | null;
  onClose: () => void;
  onSubmit: (payload: {
    name: string;
    logoUrl?: string;
    description?: string;
    displayOrder: number;
    isActive: boolean;
  }) => Promise<boolean>;
}

export const BrandFormModal: React.FC<BrandFormModalProps> = ({
  isOpen,
  editingBrand,
  isBusy,
  error,
  onClose,
  onSubmit,
}) => {
  const [name, setName] = useState('');
  const [logoUrl, setLogoUrl] = useState('');
  const [description, setDescription] = useState('');
  const [displayOrder, setDisplayOrder] = useState(0);

  useEffect(() => {
    if (editingBrand) {
      setName(editingBrand.name);
      setLogoUrl(editingBrand.logoUrl || '');
      setDescription(editingBrand.description || '');
      setDisplayOrder(editingBrand.displayOrder ?? 0);
    } else {
      setName('');
      setLogoUrl('');
      setDescription('');
      setDisplayOrder(0);
    }
  }, [editingBrand, isOpen]);

  const handleSave = async () => {
    if (!name.trim()) return;
    const ok = await onSubmit({
      name: name.trim(),
      logoUrl: logoUrl.trim() || undefined,
      description: description.trim() || undefined,
      displayOrder,
      isActive: editingBrand ? editingBrand.isActive ?? true : true,
    });
    if (ok) onClose();
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title={editingBrand ? 'Cập nhật thương hiệu' : 'Thêm thương hiệu mới'}
      size="md"
      footer={
        <>
          <Button variant="outline" onClick={onClose} disabled={isBusy}>
            Hủy
          </Button>
          <Button
            variant="primary"
            isLoading={isBusy}
            disabled={!name.trim()}
            onClick={handleSave}
          >
            Lưu thương hiệu
          </Button>
        </>
      }
    >
      <div className="space-y-3.5">
        {error && (
          <div className="p-3 rounded-2xl bg-danger-tint border border-danger/30 text-danger flex items-start gap-2">
            <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
            <span>{error}</span>
          </div>
        )}

        <Input
          label="Tên thương hiệu"
          required
          value={name}
          onChange={(e) => setName(e.target.value)}
          placeholder="Ví dụ: Apple, Samsung, Anker..."
        />

        <Input
          label="Đường dẫn ảnh logo (tùy chọn)"
          value={logoUrl}
          onChange={(e) => setLogoUrl(e.target.value)}
          placeholder="https://..."
        />

        <Input
          label="Thứ tự hiển thị"
          type="number"
          value={displayOrder}
          onChange={(e) => setDisplayOrder(Number(e.target.value) || 0)}
        />

        <Textarea
          label="Giới thiệu thương hiệu"
          rows={2}
          value={description}
          onChange={(e) => setDescription(e.target.value)}
        />
      </div>
    </Modal>
  );
};
