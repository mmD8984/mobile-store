import React, { useCallback, useEffect, useState } from 'react';
import { Edit3, Lock, Plus, RefreshCw, Search, Unlock } from 'lucide-react';
import { Store } from '@/types/models';
import { adminService } from '@/services/adminService';
import { getApiErrorMessage } from '@/services/apiClient';
import { useCatalogStore } from '@/store/useCatalogStore';
import { useUiStore } from '@/store/useUiStore';
import { DataColumn, DataTable } from '@/components/ui/DataTable';
import { Badge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { StoreFormModal } from '@/components/admin/StoreFormModal';

export const AdminStoresPage: React.FC = () => {
  const showToast = useUiStore((s) => s.showToast);
  const fetchCatalog = useCatalogStore((s) => s.fetchCatalog);

  const [stores, setStores] = useState<Store[]>([]);
  const [keyword, setKeyword] = useState('');
  const [isLoading, setIsLoading] = useState(true);

  const [modalOpen, setModalOpen] = useState(false);
  const [editingStore, setEditingStore] = useState<Store | null>(null);
  const [isBusy, setIsBusy] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const loadStores = useCallback(async () => {
    setIsLoading(true);
    try {
      const list = await adminService.getStores(keyword);
      setStores(list);
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể tải danh sách cửa hàng.'), 'warning');
    } finally {
      setIsLoading(false);
    }
  }, [keyword, showToast]);

  useEffect(() => {
    loadStores();
  }, [loadStores]);

  const columns: DataColumn<Store>[] = [
    {
      key: 'name',
      header: 'Cửa hàng',
      render: (row) => (
        <div>
          <div className="font-bold text-fg flex items-center gap-1.5">
            <span>{row.name}</span>
            {row.isMainStore && <Badge tone="accent">Trung tâm</Badge>}
          </div>
          <div className="mono text-[11px] text-fg-muted">Mã: {row.code}</div>
        </div>
      ),
    },
    {
      key: 'address',
      header: 'Địa chỉ',
      render: (row) => (
        <span className="text-fg-muted line-clamp-2 max-w-sm">{row.address}</span>
      ),
    },
    {
      key: 'contact',
      header: 'Điện thoại & Giờ mở cửa',
      render: (row) => (
        <div className="mono text-[12px]">
          <div className="font-semibold text-fg">{row.hotline}</div>
          <div className="text-fg-muted">
            {row.openTime} – {row.closeTime}
          </div>
        </div>
      ),
    },
    {
      key: 'orders',
      header: 'Đơn đang xử lý',
      align: 'center',
      render: (row) => (
        <span className="mono font-bold text-fg">
          {row.activeOrdersCount ?? 0}
        </span>
      ),
    },
    {
      key: 'status',
      header: 'Trạng thái',
      render: (row) =>
        row.isActive ? (
          <Badge tone="success">Đang hoạt động</Badge>
        ) : (
          <Badge tone="danger">Tạm đóng</Badge>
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
              setEditingStore(row);
              setFormError(null);
              setModalOpen(true);
            }}
          >
            Sửa
          </Button>
          <Button
            variant="outline"
            size="sm"
            leftIcon={
              row.isActive ? (
                <Lock className="w-3.5 h-3.5 text-warning" />
              ) : (
                <Unlock className="w-3.5 h-3.5 text-success" />
              )
            }
            onClick={async () => {
              try {
                await adminService.toggleStoreStatus(row.id, !row.isActive);
                showToast(
                  row.isActive
                    ? `Đã tạm đóng cửa hàng ${row.name}.`
                    : `Đã mở lại cửa hàng ${row.name}.`,
                  'info'
                );
                loadStores();
                fetchCatalog(true);
              } catch (err) {
                showToast(getApiErrorMessage(err), 'warning');
              }
            }}
          >
            {row.isActive ? 'Tạm đóng' : 'Mở lại'}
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
            placeholder="Tìm tên, mã hoặc địa chỉ cửa hàng..."
            className="w-full h-9 pl-9 pr-3 rounded-xl border border-line bg-muted/50 focus:bg-container focus:border-fg text-caption text-fg outline-none"
          />
        </div>

        <div className="flex items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            onClick={loadStores}
            leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
          >
            Làm mới
          </Button>
          <Button
            variant="primary"
            size="sm"
            leftIcon={<Plus className="w-4 h-4" />}
            onClick={() => {
              setEditingStore(null);
              setFormError(null);
              setModalOpen(true);
            }}
          >
            Thêm cửa hàng
          </Button>
        </div>
      </div>

      <DataTable
        columns={columns}
        data={stores}
        rowKey={(row) => row.id}
        isLoading={isLoading}
        emptyMessage="Chưa có cửa hàng nào."
      />

      <StoreFormModal
        isOpen={modalOpen}
        editingStore={editingStore}
        isBusy={isBusy}
        error={formError}
        onClose={() => setModalOpen(false)}
        onSubmit={async (payload) => {
          setIsBusy(true);
          setFormError(null);
          try {
            if (editingStore) {
              await adminService.updateStore(editingStore.id, payload);
              showToast('Đã cập nhật thông tin cửa hàng.', 'success');
            } else {
              await adminService.createStore(payload);
              showToast('Đã thêm cửa hàng mới.', 'success');
            }
            loadStores();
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
