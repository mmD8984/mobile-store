import React, { useCallback, useEffect, useState } from 'react';
import { Edit3, Plus, RefreshCw, Search, Trash2 } from 'lucide-react';
import { Brand } from '@/types/models';
import { adminService } from '@/services/adminService';
import { getApiErrorMessage } from '@/services/apiClient';
import { useCatalogStore } from '@/store/useCatalogStore';
import { useUiStore } from '@/store/useUiStore';
import { DataColumn, DataTable } from '@/components/ui/DataTable';
import { Badge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { BrandFormModal } from '@/components/admin/BrandFormModal';

export const AdminBrandsPage: React.FC = () => {
  const showToast = useUiStore((s) => s.showToast);
  const fetchCatalog = useCatalogStore((s) => s.fetchCatalog);

  const [brands, setBrands] = useState<Brand[]>([]);
  const [keyword, setKeyword] = useState('');
  const [isLoading, setIsLoading] = useState(true);

  const [modalOpen, setModalOpen] = useState(false);
  const [editingBrand, setEditingBrand] = useState<Brand | null>(null);
  const [isBusy, setIsBusy] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const loadBrands = useCallback(async () => {
    setIsLoading(true);
    try {
      const list = await adminService.getBrands(keyword);
      setBrands(list);
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể tải thương hiệu.'), 'warning');
    } finally {
      setIsLoading(false);
    }
  }, [keyword, showToast]);

  useEffect(() => {
    loadBrands();
  }, [loadBrands]);

  const columns: DataColumn<Brand>[] = [
    {
      key: 'name',
      header: 'Thương hiệu',
      render: (row) => (
        <div>
          <div className="font-bold text-fg">{row.name}</div>
          <div className="mono text-[11px] text-fg-muted">/{row.slug}</div>
        </div>
      ),
    },
    {
      key: 'desc',
      header: 'Mô tả',
      render: (row) => (
        <span className="text-fg-muted line-clamp-1">
          {row.description || '—'}
        </span>
      ),
    },
    {
      key: 'count',
      header: 'Số sản phẩm',
      align: 'right',
      render: (row) => (
        <span className="mono font-bold text-fg">{row.productCount ?? 0}</span>
      ),
    },
    {
      key: 'status',
      header: 'Trạng thái',
      render: (row) =>
        row.isActive !== false ? (
          <Badge tone="success">Đang hợp tác</Badge>
        ) : (
          <Badge tone="neutral">Tạm ngưng</Badge>
        ),
    },
    {
      key: 'actions',
      header: 'Thao tác',
      align: 'right',
      render: (row) => (
        <div className="inline-flex items-center justify-end gap-1.5">
          <Button
            variant="secondary"
            size="sm"
            leftIcon={<Edit3 className="w-3.5 h-3.5" />}
            onClick={() => {
              setEditingBrand(row);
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
                await adminService.deleteBrand(row.id);
                showToast('Đã xóa thương hiệu.', 'info');
                loadBrands();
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
            placeholder="Tìm thương hiệu..."
            className="w-full h-9 pl-9 pr-3 rounded-xl border border-line bg-muted/50 focus:bg-container focus:border-fg text-caption text-fg outline-none"
          />
        </div>

        <div className="flex items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            onClick={loadBrands}
            leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
          >
            Làm mới
          </Button>
          <Button
            variant="primary"
            size="sm"
            leftIcon={<Plus className="w-4 h-4" />}
            onClick={() => {
              setEditingBrand(null);
              setFormError(null);
              setModalOpen(true);
            }}
          >
            Thêm thương hiệu
          </Button>
        </div>
      </div>

      <DataTable
        columns={columns}
        data={brands}
        rowKey={(row) => row.id}
        isLoading={isLoading}
        emptyMessage="Chưa có thương hiệu nào."
      />

      <BrandFormModal
        isOpen={modalOpen}
        editingBrand={editingBrand}
        isBusy={isBusy}
        error={formError}
        onClose={() => setModalOpen(false)}
        onSubmit={async (payload) => {
          setIsBusy(true);
          setFormError(null);
          try {
            if (editingBrand) {
              await adminService.updateBrand(editingBrand.id, payload);
              showToast('Đã cập nhật thương hiệu.', 'success');
            } else {
              await adminService.createBrand(payload);
              showToast('Đã thêm thương hiệu mới.', 'success');
            }
            loadBrands();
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
