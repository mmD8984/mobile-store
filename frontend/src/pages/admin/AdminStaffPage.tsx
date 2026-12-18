import React, { useCallback, useEffect, useState } from 'react';
import {
  ArrowRightLeft,
  History,
  Lock,
  Plus,
  RefreshCw,
  Search,
  Unlock,
} from 'lucide-react';
import { Store } from '@/types/models';
import {
  adminService,
  StaffAssignmentHistory,
  StaffMember,
} from '@/services/adminService';
import { getApiErrorMessage } from '@/services/apiClient';
import { useUiStore } from '@/store/useUiStore';
import { DataColumn, DataTable } from '@/components/ui/DataTable';
import { Badge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { StaffCreateModal } from '@/components/admin/StaffCreateModal';
import { StaffTransferModal } from '@/components/admin/StaffTransferModal';
import { StaffAssignmentHistoryModal } from '@/components/admin/StaffAssignmentHistoryModal';

export const AdminStaffPage: React.FC = () => {
  const showToast = useUiStore((s) => s.showToast);

  const [staffList, setStaffList] = useState<StaffMember[]>([]);
  const [stores, setStores] = useState<Store[]>([]);
  const [isLoading, setIsLoading] = useState(true);

  const [storeFilter, setStoreFilter] = useState<number | undefined>();
  const [roleFilter, setRoleFilter] = useState('ALL');
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [keyword, setKeyword] = useState('');

  const [createOpen, setCreateOpen] = useState(false);
  const [transferTarget, setTransferTarget] = useState<StaffMember | null>(null);
  const [isBusy, setIsBusy] = useState(false);
  const [modalError, setModalError] = useState<string | null>(null);

  const [historyOpen, setHistoryOpen] = useState(false);
  const [historyStaffName, setHistoryStaffName] = useState<string | undefined>();
  const [assignments, setAssignments] = useState<StaffAssignmentHistory[]>([]);
  const [loadingHistory, setLoadingHistory] = useState(false);

  const loadData = useCallback(async () => {
    setIsLoading(true);
    try {
      const [sfs, sts] = await Promise.all([
        adminService.getStaffList({
          storeId: storeFilter,
          role: roleFilter,
          status: statusFilter,
          keyword,
        }),
        adminService.getStores(),
      ]);
      setStaffList(sfs);
      setStores(sts);
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể tải danh sách nhân sự.'), 'warning');
    } finally {
      setIsLoading(false);
    }
  }, [storeFilter, roleFilter, statusFilter, keyword, showToast]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const openHistory = async (member?: StaffMember) => {
    setHistoryStaffName(member?.fullName);
    setHistoryOpen(true);
    setLoadingHistory(true);
    try {
      const list = await adminService.getStaffAssignments(member?.id);
      setAssignments(list);
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    } finally {
      setLoadingHistory(false);
    }
  };

  const columns: DataColumn<StaffMember>[] = [
    {
      key: 'name',
      header: 'Nhân viên',
      render: (row) => (
        <div>
          <div className="font-bold text-fg">{row.fullName}</div>
          <div className="mono text-[11px] text-fg-muted">
            Mã NV: {row.employeeCode}
          </div>
        </div>
      ),
    },
    {
      key: 'role',
      header: 'Chức danh & Vai trò',
      render: (row) => (
        <div className="space-y-1">
          <div className="text-fg font-medium">{row.jobTitle}</div>
          <Badge tone={row.role === 'ADMIN' ? 'accent' : 'info'}>
            {row.role === 'ADMIN' ? 'Quản trị viên' : 'Nhân viên cửa hàng'}
          </Badge>
        </div>
      ),
    },
    {
      key: 'account',
      header: 'Tài khoản đăng nhập',
      render: (row) => (
        <div className="mono text-[12px] text-fg">
          {row.phoneNumber || row.email || '—'}
        </div>
      ),
    },
    {
      key: 'store',
      header: 'Cửa hàng phụ trách',
      render: (row) => (
        <span className="font-medium text-fg">
          {row.role === 'ADMIN'
            ? 'Toàn hệ thống'
            : row.storeName || 'Chưa phân công'}
        </span>
      ),
    },
    {
      key: 'status',
      header: 'Trạng thái',
      render: (row) =>
        row.status === 'ACTIVE' ? (
          <Badge tone="success">Đang làm việc</Badge>
        ) : (
          <Badge tone="danger">Đã khóa</Badge>
        ),
    },
    {
      key: 'actions',
      header: 'Thao tác',
      align: 'right',
      render: (row) => (
        <div className="inline-flex items-center justify-end gap-1.5">
          {row.role === 'STAFF' && (
            <>
              <Button
                variant="secondary"
                size="sm"
                leftIcon={<ArrowRightLeft className="w-3.5 h-3.5" />}
                onClick={() => {
                  setTransferTarget(row);
                  setModalError(null);
                }}
              >
                Điều chuyển
              </Button>
              <Button
                variant="ghost"
                size="sm"
                leftIcon={<History className="w-3.5 h-3.5" />}
                onClick={() => openHistory(row)}
              >
                Lịch sử
              </Button>
            </>
          )}

          <Button
            variant="outline"
            size="sm"
            leftIcon={
              row.status === 'ACTIVE' ? (
                <Lock className="w-3.5 h-3.5 text-danger" />
              ) : (
                <Unlock className="w-3.5 h-3.5 text-success" />
              )
            }
            onClick={async () => {
              try {
                const nextStatus = row.status === 'ACTIVE' ? 'LOCKED' : 'ACTIVE';
                await adminService.updateStaffStatus(row.id, nextStatus);
                showToast(
                  nextStatus === 'LOCKED'
                    ? `Đã khóa tài khoản ${row.fullName}.`
                    : `Đã mở khóa tài khoản ${row.fullName}.`,
                  'info'
                );
                loadData();
              } catch (err) {
                showToast(getApiErrorMessage(err), 'warning');
              }
            }}
          >
            {row.status === 'ACTIVE' ? 'Khóa' : 'Mở khóa'}
          </Button>
        </div>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      {/* Filter Bar */}
      <div className="rounded-3xl border border-line bg-container p-4 flex flex-wrap items-center justify-between gap-3 shadow-sm">
        <div className="flex flex-wrap items-center gap-2">
          <select
            aria-label="Cửa hàng"
            value={storeFilter ?? ''}
            onChange={(e) =>
              setStoreFilter(
                e.target.value ? Number(e.target.value) : undefined
              )
            }
            className="h-9 px-3 rounded-xl border border-line bg-muted/50 text-caption font-semibold text-fg outline-none cursor-pointer"
          >
            <option value="">Tất cả cửa hàng</option>
            {stores.map((s) => (
              <option key={s.id} value={s.id}>
                {s.name}
              </option>
            ))}
          </select>

          <select
            aria-label="Vai trò"
            value={roleFilter}
            onChange={(e) => setRoleFilter(e.target.value)}
            className="h-9 px-3 rounded-xl border border-line bg-muted/50 text-caption font-semibold text-fg outline-none cursor-pointer"
          >
            <option value="ALL">Mọi vai trò</option>
            <option value="STAFF">Nhân viên cửa hàng</option>
            <option value="ADMIN">Quản trị viên</option>
          </select>

          <select
            aria-label="Trạng thái"
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value)}
            className="h-9 px-3 rounded-xl border border-line bg-muted/50 text-caption font-semibold text-fg outline-none cursor-pointer"
          >
            <option value="ALL">Mọi trạng thái</option>
            <option value="ACTIVE">Đang làm việc</option>
            <option value="LOCKED">Đã khóa</option>
          </select>

          <div className="relative">
            <Search className="w-4 h-4 text-fg-subtle absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
            <input
              type="text"
              value={keyword}
              onChange={(e) => setKeyword(e.target.value)}
              placeholder="Tên, mã NV, SĐT..."
              className="h-9 pl-9 pr-3 w-52 rounded-xl border border-line bg-muted/50 focus:bg-container focus:border-fg text-caption text-fg outline-none"
            />
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <Button
            variant="secondary"
            size="sm"
            leftIcon={<History className="w-3.5 h-3.5" />}
            onClick={() => openHistory()}
          >
            Lịch sử điều chuyển
          </Button>
          <Button
            variant="outline"
            size="sm"
            onClick={loadData}
            leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
          >
            Làm mới
          </Button>
          <Button
            variant="primary"
            size="sm"
            leftIcon={<Plus className="w-4 h-4" />}
            onClick={() => {
              setModalError(null);
              setCreateOpen(true);
            }}
          >
            Thêm nhân viên
          </Button>
        </div>
      </div>

      <DataTable
        columns={columns}
        data={staffList}
        rowKey={(row) => row.id}
        isLoading={isLoading}
        emptyMessage="Không tìm thấy nhân sự phù hợp."
      />

      <StaffCreateModal
        isOpen={createOpen}
        stores={stores}
        isBusy={isBusy}
        error={modalError}
        onClose={() => setCreateOpen(false)}
        onSubmit={async (payload) => {
          setIsBusy(true);
          setModalError(null);
          try {
            await adminService.createStaff(payload);
            showToast('Đã cấp tài khoản nhân sự mới.', 'success');
            loadData();
            return true;
          } catch (err) {
            setModalError(getApiErrorMessage(err));
            return false;
          } finally {
            setIsBusy(false);
          }
        }}
      />

      <StaffTransferModal
        staff={transferTarget}
        stores={stores}
        isBusy={isBusy}
        error={modalError}
        onClose={() => setTransferTarget(null)}
        onConfirm={async (toStoreId, reason) => {
          if (!transferTarget) return false;
          setIsBusy(true);
          setModalError(null);
          try {
            await adminService.transferStaffStore(
              transferTarget.id,
              toStoreId,
              reason
            );
            showToast(
              `Đã điều chuyển ${transferTarget.fullName} sang cửa hàng mới.`,
              'success'
            );
            loadData();
            return true;
          } catch (err) {
            setModalError(getApiErrorMessage(err));
            return false;
          } finally {
            setIsBusy(false);
          }
        }}
      />

      <StaffAssignmentHistoryModal
        isOpen={historyOpen}
        staffName={historyStaffName}
        assignments={assignments}
        isLoading={loadingHistory}
        onClose={() => setHistoryOpen(false)}
      />
    </div>
  );
};
