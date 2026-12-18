import React from 'react';
import { StaffAssignmentHistory } from '@/services/adminService';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { DataColumn, DataTable } from '@/components/ui/DataTable';
import { formatDateTimeVi } from '@/utils/formatters';

interface StaffAssignmentHistoryModalProps {
  isOpen: boolean;
  staffName?: string;
  assignments: StaffAssignmentHistory[];
  isLoading: boolean;
  onClose: () => void;
}

export const StaffAssignmentHistoryModal: React.FC<
  StaffAssignmentHistoryModalProps
> = ({ isOpen, staffName, assignments, isLoading, onClose }) => {
  const columns: DataColumn<StaffAssignmentHistory>[] = [
    {
      key: 'time',
      header: 'Thời điểm',
      render: (row) => (
        <span className="mono text-[11.5px] text-fg-muted">
          {formatDateTimeVi(row.assignedAt)}
        </span>
      ),
    },
    {
      key: 'staff',
      header: 'Nhân sự',
      render: (row) => (
        <div>
          <div className="font-semibold text-fg">{row.staffName}</div>
          {row.employeeCode && (
            <div className="mono text-[11px] text-fg-subtle">
              {row.employeeCode}
            </div>
          )}
        </div>
      ),
    },
    {
      key: 'transfer',
      header: 'Nội dung phân công',
      render: (row) => (
        <div>
          <div className="font-medium text-fg">
            {row.fromStoreName} → <strong className="text-accent-strong">{row.toStoreName}</strong>
          </div>
          {row.reason && (
            <div className="text-[11.5px] text-fg-muted">{row.reason}</div>
          )}
        </div>
      ),
    },
    {
      key: 'admin',
      header: 'Người quyết định',
      render: (row) => (
        <span className="text-fg-muted">{row.assignedByAdminName}</span>
      ),
    },
  ];

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title="Lịch sử phân công & điều chuyển"
      subtitle={
        staffName ? `Nhân sự: ${staffName}` : 'Toàn bộ lịch sử phân công nhân sự'
      }
      size="xl"
      footer={
        <Button variant="primary" onClick={onClose}>
          Đóng
        </Button>
      }
    >
      <DataTable
        columns={columns}
        data={assignments}
        rowKey={(row) => row.id}
        isLoading={isLoading}
        emptyMessage="Chưa có lịch sử điều chuyển nào."
      />
    </Modal>
  );
};
