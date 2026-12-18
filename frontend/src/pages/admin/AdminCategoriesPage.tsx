import React, { useCallback, useEffect, useState } from 'react';
import { Edit3, Eye, EyeOff, Plus, RefreshCw, Search, Trash2 } from 'lucide-react';
import { Category } from '@/types/models';
import { adminService } from '@/services/adminService';
import { getApiErrorMessage } from '@/services/apiClient';
import { useCatalogStore } from '@/store/useCatalogStore';
import { useUiStore } from '@/store/useUiStore';
import { DataColumn, DataTable } from '@/components/ui/DataTable';
import { Badge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { CategoryFormModal } from '@/components/admin/CategoryFormModal';

export const AdminCategoriesPage: React.FC = () => {
  const showToast = useUiStore((s) => s.showToast);
  const fetchCatalog = useCatalogStore((s) => s.fetchCatalog);

  const [categories, setCategories] = useState<Category[]>([]);
  const [keyword, setKeyword] = useState('');
  const [isLoading, setIsLoading] = useState(true);

  const [modalOpen, setModalOpen] = useState(false);
  const [editingCategory, setEditingCategory] = useState<Category | null>(null);
  const [isBusy, setIsBusy] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const loadCategories = useCallback(async () => {
    setIsLoading(true);
    try {
      const list = await adminService.getCategories(keyword);
      setCategories(list);
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể tải danh mục.'), 'warning');
    } finally {
      setIsLoading(false);
    }
  }, [keyword, showToast]);

  useEffect(() => {
    loadCategories();
  }, [loadCategories]);

  const rootCategories = categories.filter((c) => !c.parentId);

  const columns: DataColumn<Category>[] = [
    {
      key: 'name',
      header: 'Tên danh mục',
      render: (row) => (
        <div>
          <div className="font-bold text-fg">{row.name}</div>
          <div className="mono text-[11px] text-fg-muted">/{row.slug}</div>
        </div>
      ),
    },
    {
      key: 'parent',
      header: 'Danh mục cha',
      render: (row) =>
        row.parentName ? (
          <Badge tone="info">{row.parentName}</Badge>
        ) : (
          <Badge tone="neutral">Danh mục gốc</Badge>
        ),
    },
    {
      key: 'order',
      header: 'Thứ tự',
      align: 'center',
      render: (row) => (
        <span className="mono font-semibold text-fg">
          {row.displayOrder ?? 0}
        </span>
      ),
    },
    {
      key: 'count',
      header: 'Sản phẩm',
      align: 'right',
      render: (row) => (
        <span className="mono font-bold text-fg">{row.productCount ?? 0}</span>
      ),
    },
    {
      key: 'status',
      header: 'Hiển thị',
      render: (row) =>
        row.isActive ? (
          <Badge tone="success">Đang hiển thị</Badge>
        ) : (
          <Badge tone="neutral">Đang ẩn</Badge>
        ),
    },
    {
      key: 'actions',
      header: 'Thao tác',
      align: 'right',
      render: (row) => (
        <div className="inline-flex items-center justify-end gap-1.5">
          <Button
            variant="ghost"
            size="sm"
            onClick={async () => {
              try {
                await adminService.toggleCategoryVisibility(
                  row.id,
                  !row.isActive
                );
                showToast('Đã cập nhật trạng thái hiển thị danh mục.', 'info');
                loadCategories();
                fetchCatalog(true);
              } catch (err) {
                showToast(getApiErrorMessage(err), 'warning');
              }
            }}
            leftIcon={
              row.isActive ? (
                <EyeOff className="w-3.5 h-3.5" />
              ) : (
                <Eye className="w-3.5 h-3.5" />
              )
            }
          >
            {row.isActive ? 'Ẩn' : 'Hiện'}
          </Button>
          <Button
            variant="secondary"
            size="sm"
            leftIcon={<Edit3 className="w-3.5 h-3.5" />}
            onClick={() => {
              setEditingCategory(row);
              setFormError(null);
              setModalOpen(true);
            }}
          >
            Sửa
          </Button>
          <Button
            variant="outline"
            size="sm"
            leftIcon={<Trash2 className="w-3.5 h-3.5 text-danger" />}
            onClick={async () => {
              try {
                await adminService.deleteCategory(row.id);
                showToast('Đã xóa danh mục.', 'info');
                loadCategories();
                fetchCatalog(true);
              } catch (err) {
                showToast(getApiErrorMessage(err), 'warning');
              }
            }}
          >
            Xóa
          </Button>
        </div>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      <div className="rounded-3xl border border-line bg-container p-4 flex flex-wrap items-center justify-between gap-3 shadow-sm">
        <div className="relative w-full sm:w-72">
          <Search className="w-4 h-4 text-fg-subtle absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
          <input
            type="text"
            value={keyword}
            onChange={(e) => setKeyword(e.target.value)}
            placeholder="Tìm tên danh mục..."
            className="w-full h-9 pl-9 pr-3 rounded-xl border border-line bg-muted/50 focus:bg-container focus:border-fg text-caption text-fg outline-none"
          />
        </div>

        <div className="flex items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            onClick={loadCategories}
            leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
          >
            Làm mới
          </Button>
          <Button
            variant="primary"
            size="sm"
            leftIcon={<Plus className="w-4 h-4" />}
            onClick={() => {
              setEditingCategory(null);
              setFormError(null);
              setModalOpen(true);
            }}
          >
            Thêm danh mục
          </Button>
        </div>
      </div>

      <DataTable
        columns={columns}
        data={categories}
        rowKey={(row) => row.id}
        isLoading={isLoading}
        emptyMessage="Chưa có danh mục nào."
      />

      <CategoryFormModal
        isOpen={modalOpen}
        editingCategory={editingCategory}
        rootCategories={rootCategories}
        isBusy={isBusy}
        error={formError}
        onClose={() => setModalOpen(false)}
        onSubmit={async (payload) => {
          setIsBusy(true);
          setFormError(null);
          try {
            if (editingCategory) {
              await adminService.updateCategory(editingCategory.id, payload);
              showToast('Đã cập nhật danh mục.', 'success');
            } else {
              await adminService.createCategory(payload);
              showToast('Đã thêm danh mục mới.', 'success');
            }
            loadCategories();
            fetchCatalog(true);
            return true;
          } catch (err) {
            setFormError(getApiErrorMessage(err));
            return false;
          } finally {
            setIsBusy(false);
          }
        }}
      />
    </div>
  );
};
