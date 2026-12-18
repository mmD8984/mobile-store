import React from 'react';
import {
  getOrderStatusLabel,
  getPaymentStatusDisplayLabel,
} from '@/utils/formatters';

export type BadgeTone =
  | 'neutral'
  | 'accent'
  | 'success'
  | 'warning'
  | 'danger'
  | 'info';

const toneClasses: Record<BadgeTone, string> = {
  neutral: 'bg-muted text-fg-muted border-line',
  accent: 'bg-accent-tint text-accent-strong border-accent-strong/30',
  success: 'bg-success-tint text-success border-success/30',
  warning: 'bg-warning-tint text-warning border-warning/30',
  danger: 'bg-danger-tint text-danger border-danger/30',
  info: 'bg-info-tint text-info border-info/25',
};

interface BadgeProps {
  tone?: BadgeTone;
  children: React.ReactNode;
  className?: string;
}

export const Badge: React.FC<BadgeProps> = ({
  tone = 'neutral',
  children,
  className = '',
}) => (
  <span
    className={`inline-flex items-center gap-1 px-2.5 py-0.5 rounded-lg border text-[11.5px] font-semibold ${toneClasses[tone]} ${className}`}
  >
    {children}
  </span>
);

export const OrderStatusBadge: React.FC<{ status: string }> = ({ status }) => {
  const tone: BadgeTone =
    status === 'COMPLETED'
      ? 'success'
      : status === 'CANCELLED'
      ? 'neutral'
      : status === 'DELIVERY_FAILED'
      ? 'warning'
      : status === 'SHIPPING' || status === 'READY_FOR_PICKUP'
      ? 'info'
      : 'accent';

  return <Badge tone={tone}>{getOrderStatusLabel(status)}</Badge>;
};

export const PaymentStatusBadge: React.FC<{
  status: string;
  actualPaymentMethod?: string | null;
}> = ({ status, actualPaymentMethod }) => {
  const tone: BadgeTone =
    status === 'PAID'
      ? 'success'
      : status === 'REFUND_PENDING'
      ? 'warning'
      : status === 'REFUNDED' || status === 'PARTIALLY_REFUNDED'
      ? 'info'
      : status === 'FAILED'
      ? 'danger'
      : 'neutral';

  return (
    <Badge tone={tone}>
      {getPaymentStatusDisplayLabel(status, actualPaymentMethod)}
    </Badge>
  );
};

export const StockAlertBadge: React.FC<{ level?: string }> = ({ level }) => {
  if (level === 'OUT_OF_STOCK') {
    return <Badge tone="danger">Hết hàng</Badge>;
  }
  if (level === 'LOW_STOCK') {
    return <Badge tone="warning">Sắp hết</Badge>;
  }
  return <Badge tone="success">Còn hàng</Badge>;
};
