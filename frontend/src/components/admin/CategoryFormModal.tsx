import React, { useEffect, useState } from 'react';
import { AlertCircle, Plus, Trash2 } from 'lucide-react';
import { Category, SpecFilterTemplateField } from '@/types/models';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { Input, Select, Textarea } from '@/components/ui/Input';

interface CategoryFormModalProps {
  isOpen: boolean;
  editingCategory: Category | null;
  rootCategories: Category[];
  isBusy: boolean;
  error: string | null;
  onClose: () => void;
  onSubmit: (payload: {
    parentId: number | null;
    name: string;
    description?: string;
    specFilterTemplate?: SpecFilterTemplateField[];
    displayOrder: number;
    isActive: boolean;
  }) => Promise<boolean>;
}

export const CategoryFormModal: React.FC<CategoryFormModalProps> = ({
  isOpen,
  editingCategory,
  rootCategories,
  isBusy,
  error,
  onClose,
  onSubmit,
}) => {
  const [parentId, setParentId] = useState<string>('');
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [displayOrder, setDisplayOrder] = useState<number>(0);
  const [specRows, setSpecRows] = useState<
    Array<{ key: string; label: string; valuesCsv: string }>
  >([]);

  useEffect(() => {
    if (editingCategory) {
      setParentId(
        editingCategory.parentId ? String(editingCategory.parentId) : ''
      );
      setName(editingCategory.name);
      setDescription(editingCategory.description || '');
      setDisplayOrder(editingCategory.displayOrder ?? 0);
      setSpecRows(
        (editingCategory.specFilterTemplate || []).map((f) => ({
          key: f.key,
          label: f.label,
          valuesCsv: (f.values || []).map((v) => String(v)).join(', '),
        }))
      );
    } else {
      setParentId('');
      setName('');
      setDescription('');
      setDisplayOrder(0);
      setSpecRows([]);
    }
  }, [editingCategory, isOpen]);

  const handleSave = async () => {
    if (!name.trim()) return;
    const specFilterTemplate: SpecFilterTemplateField[] = specRows
      .filter((r) => r.key.trim() && r.label.trim())
      .map((r) => ({
        key: r.key.trim(),
        label: r.label.trim(),
        values: r.valuesCsv
          .split(',')
          .map((s) => s.trim())
          .filter(Boolean),
      }));

    const ok = await onSubmit({
      parentId: parentId ? Number(parentId) : null,
      name: name.trim(),
      description: description.trim() || undefined,
      specFilterTemplate,
      displayOrder,
      isActive: editingCategory ? editingCategory.isActive : true,
    });
    if (ok) onClose();
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title={editingCategory ? 'Cập nhật danh mục' : 'Thêm danh mục mới'}
      size="lg"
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
            Lưu danh mục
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

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <Select
            label="Danh mục cấp cha"
            value={parentId}
            onChange={(e) => setParentId(e.target.value)}
          >
            <option value="">Danh mục gốc (Cấp 1)</option>
            {rootCategories
              .filter((c) => c.id !== editingCategory?.id)
              .map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name}
                </option>
              ))}
          </Select>

          <Input
            label="Thứ tự sắp xếp"
            type="number"
            value={displayOrder}
            onChange={(e) => setDisplayOrder(Number(e.target.value) || 0)}
          />
        </div>

        <Input
          label="Tên danh mục"
          required
          value={name}
          onChange={(e) => setName(e.target.value)}
          placeholder="Ví dụ: Điện thoại cao cấp"
        />

        <Textarea
          label="Mô tả ngắn"
          rows={2}
          value={description}
          onChange={(e) => setDescription(e.target.value)}
          placeholder="Mô tả nhóm sản phẩm..."
        />

        {/* Cấu hình bộ lọc thông số kỹ thuật động theo danh mục (CN 21) */}
        <div className="p-3.5 rounded-2xl border border-line bg-muted/30 space-y-2.5 text-caption">
          <div className="flex items-center justify-between">
            <div>
              <div className="font-bold text-fg">
                Tiêu chí lọc thông số kỹ thuật trên trang mua sắm
              </div>
              <div className="text-[11px] text-fg-muted">
                Các thông số này sẽ hiển thị tự động khi khách hàng xem danh mục
              </div>
            </div>
            <Button
              type="button"
              size="sm"
              variant="secondary"
              leftIcon={<Plus className="w-3.5 h-3.5" />}
              onClick={() =>
                setSpecRows((prev) => [
                  ...prev,
                  { key: '', label: '', valuesCsv: '' },
                ])
              }
            >
              Thêm tiêu chí
            </Button>
          </div>

          {specRows.map((row, idx) => (
            <div key={idx} className="grid grid-cols-12 gap-2 items-center">
              <input
                type="text"
                value={row.key}
                onChange={(e) =>
                  setSpecRows((prev) =>
                    prev.map((r, i) =>
                      i === idx ? { ...r, key: e.target.value } : r
                    )
                  )
                }
                placeholder="Mã thuộc tính (VD: ram)"
                className="col-span-3 h-8 px-2.5 rounded-lg border border-line bg-container mono text-[12px] text-fg"
              />
              <input
                type="text"
                value={row.label}
                onChange={(e) =>
                  setSpecRows((prev) =>
                    prev.map((r, i) =>
                      i === idx ? { ...r, label: e.target.value } : r
                    )
                  )
                }
                placeholder="Nhãn hiển thị (VD: RAM)"
                className="col-span-3 h-8 px-2.5 rounded-lg border border-line bg-container text-[12px] text-fg"
              />
              <input
                type="text"
                value={row.valuesCsv}
                onChange={(e) =>
                  setSpecRows((prev) =>
                    prev.map((r, i) =>
                      i === idx ? { ...r, valuesCsv: e.target.value } : r
                    )
                  )
                }
                placeholder="Giá trị cách nhau dấu phẩy (VD: 8GB, 12GB)"
                className="col-span-5 h-8 px-2.5 rounded-lg border border-line bg-container text-[12px] text-fg"
              />
              <button
                type="button"
                onClick={() =>
                  setSpecRows((prev) => prev.filter((_, i) => i !== idx))
                }
                className="col-span-1 text-danger flex justify-center cursor-pointer"
              >
                <Trash2 className="w-4 h-4" />
              </button>
            </div>
          ))}
        </div>
      </div>
    </Modal>
  );
};
