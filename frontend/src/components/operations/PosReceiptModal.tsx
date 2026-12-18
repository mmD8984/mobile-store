import React from 'react';
import { CheckCircle2, Printer } from 'lucide-react';
import { Order } from '@/types/models';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import {
  formatCurrencyVnd,
  formatDateTimeVi,
  getPaymentMethodLabel,
} from '@/utils/formatters';

interface PosReceiptModalProps {
  order: Order | null;
  onClose: () => void;
}

export const PosReceiptModal: React.FC<PosReceiptModalProps> = ({
  order,
  onClose,
}) => {
  if (!order) return null;

  return (
    <Modal
      isOpen={Boolean(order)}
      onClose={onClose}
      title="Hóa đơn bán hàng tại quầy"
      subtitle={`Mã hóa đơn: ${order.orderCode} • ${order.storeName}`}
      size="md"
      footer={
        <>
          <Button variant="outline" onClick={onClose}>
            Đóng
          </Button>
          <Button
            variant="primary"
            leftIcon={<Printer className="w-4 h-4" />}
            onClick={() => window.print()}
          >
            In hóa đơn
          </Button>
        </>
      }
    >
      <div className="space-y-4">
        <div className="p-3.5 rounded-2xl bg-success-tint border border-success/30 text-success flex items-center gap-2 font-semibold">
          <CheckCircle2 className="w-4 h-4 shrink-0" />
          <span>Đã hoàn tất xuất bán và kích hoạt bảo hành điện tử</span>
        </div>

        {order.paymentMethod === 'VIETQR' &&
          order.paymentStatus !== 'PAID' &&
          order.paymentInfo?.vietqrImageUrl && (
            <div className="rounded-2xl border border-line bg-white p-3 flex flex-col items-center">
              <img
                src={order.paymentInfo.vietqrImageUrl}
                alt="Mã QR thanh toán"
                className="w-48 h-48 object-contain"
              />
              <span className="text-[11.5px] text-slate-600 mt-1">
                Mã QR chuyển khoản thanh toán tại quầy
              </span>
            </div>
          )}

        <div className="p-3.5 rounded-2xl border border-line bg-muted/30 space-y-1">
          <div>
            Khách hàng: <strong className="text-fg">{order.customerName}</strong> ({order.customerPhone})
          </div>
          <div>
            Thời gian: <span className="mono">{formatDateTimeVi(order.createdAt)}</span>
          </div>
          <div>
            Thanh toán: <strong className="text-fg">{getPaymentMethodLabel(order.paymentMethod)}</strong>
          </div>
        </div>

        <div className="divide-y divide-line border border-line rounded-2xl overflow-hidden">
          {order.items.map((item) => (
            <div key={item.id} className="p-3 space-y-1">
              <div className="flex justify-between gap-2 font-semibold text-fg">
                <span>
                  {item.productNameSnapshot} ({item.skuNameSnapshot}) x{item.quantity}
                </span>
                <span className="mono">{formatCurrencyVnd(item.totalAmount)}</span>
              </div>
              {item.assignedImeis && item.assignedImeis.length > 0 && (
                <div className="mono text-[11px] text-accent-strong">
                  IMEI bảo hành: {item.assignedImeis.join(', ')}
                </div>
              )}
            </div>
          ))}
        </div>

        <div className="pt-2 border-t border-line flex justify-between items-baseline">
          <span className="font-bold text-fg">Tổng thanh toán</span>
          <span className="mono text-title font-extrabold text-danger">
            {formatCurrencyVnd(order.totalAmount)}
          </span>
        </div>
      </div>
    </Modal>
  );
};
