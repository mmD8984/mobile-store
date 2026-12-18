import React from 'react';
import { Order } from '@/types/models';
import { DataColumn, DataTable } from '@/components/ui/DataTable';
import { Badge, OrderStatusBadge, PaymentStatusBadge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import {
  formatCurrencyVnd,
  formatDateTimeVi,
  getOrderChannelLabel,
} from '@/utils/formatters';

interface ManagedOrdersTableProps {
  orders: Order[];
  isLoading: boolean;
  showStoreColumn?: boolean;
  onSelectOrder: (orderId: number) => void;
}

export const ManagedOrdersTable: React.FC<ManagedOrdersTableProps> = ({
  orders,
  isLoading,
  showStoreColumn = true,
  onSelectOrder,
}) => {
  const columns: DataColumn<Order>[] = [
    {
      key: 'orderCode',
      header: 'Mã đơn',
      render: (row) => (
        <div>
          <div className="mono font-bold text-fg">{row.orderCode}</div>
          <div className="text-[11px] text-fg-subtle">
            {formatDateTimeVi(row.createdAt)}
          </div>
        </div>
      ),
    },
    {
      key: 'customer',
      header: 'Khách hàng',
      render: (row) => (
        <div>
          <div className="font-semibold text-fg">{row.customerName}</div>
          <div className="mono text-[11.5px] text-fg-muted">
            {row.customerPhone}
          </div>
        </div>
      ),
    },
    ...(showStoreColumn
      ? [
          {
            key: 'store',
            header: 'Cửa hàng',
            render: (row: Order) => (
              <span className="font-medium text-fg">{row.storeName}</span>
            ),
          },
        ]
      : []),
    {
      key: 'channel',
      header: 'Hình thức',
      render: (row) => (
        <Badge tone="info">{getOrderChannelLabel(row.orderChannel)}</Badge>
      ),
    },
    {
      key: 'status',
      header: 'Trạng thái đơn',
      render: (row) => <OrderStatusBadge status={row.orderStatus} />,
    },
    {
      key: 'payment',
      header: 'Thanh toán',
      render: (row) => (
        <PaymentStatusBadge
          status={row.paymentStatus}
          actualPaymentMethod={row.actualPaymentMethod}
        />
      ),
    },
    {
      key: 'total',
      header: 'Tổng tiền',
      align: 'right',
      render: (row) => (
        <span className="mono font-bold text-danger">
          {formatCurrencyVnd(row.totalAmount)}
        </span>
      ),
    },
    {
      key: 'actions',
      header: 'Thao tác',
      align: 'right',
      render: (row) => (
        <Button
          variant="secondary"
          size="sm"
          onClick={(e) => {
            e.stopPropagation();
            onSelectOrder(row.id);
          }}
        >
          Xử lý
        </Button>
      ),
    },
  ];

  return (
    <DataTable
      columns={columns}
      data={orders}
      rowKey={(row) => row.id}
      isLoading={isLoading}
      loadingMessage="Đang tải danh sách đơn hàng..."
      emptyMessage="Không có đơn hàng nào khớp với bộ lọc hiện tại."
      onRowClick={(row) => onSelectOrder(row.id)}
    />
  );
};
