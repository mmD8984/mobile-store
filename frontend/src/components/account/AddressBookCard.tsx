import React from 'react';
import { Edit3, MapPin, Plus, Star, Trash2 } from 'lucide-react';
import { UserAddress } from '@/types/models';
import { Button } from '@/components/ui/Button';
import { EmptyState } from '@/components/ui/StateViews';

interface AddressBookCardProps {
  addresses: UserAddress[];
  onAdd: () => void;
  onEdit: (addr: UserAddress) => void;
  onSetDefault: (addressId: number) => void;
  onDelete: (addressId: number) => void;
}

export const AddressBookCard: React.FC<AddressBookCardProps> = ({
  addresses,
  onAdd,
  onEdit,
  onSetDefault,
  onDelete,
}) => {
  return (
    <div className="rounded-3xl border border-line bg-container p-6 space-y-4 shadow-sm">
      <div className="flex items-center justify-between gap-3 pb-3.5 border-b border-line flex-wrap">
        <div className="flex items-center gap-2.5">
          <div className="w-10 h-10 rounded-2xl bg-accent-tint text-accent-strong flex items-center justify-center">
            <MapPin className="w-5 h-5" />
          </div>
          <div>
            <h2 className="m-0 text-subsection font-bold text-fg">
              Sổ địa chỉ nhận hàng ({addresses.length})
            </h2>
            <p className="m-0 text-[12px] text-fg-muted">
              Lưu sẵn địa chỉ để đặt hàng nhanh hơn trong các lần mua tiếp theo
            </p>
          </div>
        </div>

        <Button
          variant="primary"
          size="sm"
          leftIcon={<Plus className="w-4 h-4" />}
          onClick={onAdd}
        >
          Thêm địa chỉ
        </Button>
      </div>

      {addresses.length === 0 ? (
        <EmptyState
          icon={<MapPin className="w-6 h-6" />}
          title="Chưa có địa chỉ nhận hàng"
          description="Hãy thêm địa chỉ nhận hàng mặc định để thanh toán thuận tiện hơn."
          action={
            <Button
              variant="primary"
              leftIcon={<Plus className="w-4 h-4" />}
              onClick={onAdd}
            >
              Thêm địa chỉ đầu tiên
            </Button>
          }
        />
      ) : (
        <div className="space-y-3">
          {addresses.map((addr) => (
            <div
              key={addr.id}
              className={`p-4 rounded-2xl border transition-colors ${
                addr.isDefault
                  ? 'border-accent-strong bg-accent-tint/40'
                  : 'border-line bg-muted/25'
              }`}
            >
              <div className="flex flex-col sm:flex-row sm:items-start justify-between gap-3">
                <div className="space-y-1 text-caption">
                  <div className="flex items-center gap-2 flex-wrap">
                    <span className="font-bold text-meta text-fg">
                      {addr.recipientName}
                    </span>
                    <span className="mono text-fg-muted font-semibold">
                      {addr.recipientPhone}
                    </span>
                    <span className="px-2 py-0.5 rounded-md bg-container border border-line text-[11px] font-semibold text-fg-muted">
                      {addr.label}
                    </span>
                    {addr.isDefault && (
                      <span className="px-2 py-0.5 rounded-md bg-accent text-on-accent text-[10.5px] font-bold">
                        Mặc định
                      </span>
                    )}
                  </div>
                  <div className="text-fg-muted">
                    {addr.fullAddress ||
                      `${addr.streetAddress}, ${addr.ward}, ${addr.district}, ${addr.province}`}
                  </div>
                </div>

                <div className="flex items-center gap-1.5 shrink-0">
                  {!addr.isDefault && (
                    <Button
                      variant="secondary"
                      size="sm"
                      leftIcon={<Star className="w-3.5 h-3.5" />}
                      onClick={() => onSetDefault(addr.id)}
                    >
                      Đặt mặc định
                    </Button>
                  )}
                  <Button
                    variant="outline"
                    size="sm"
                    leftIcon={<Edit3 className="w-3.5 h-3.5" />}
                    onClick={() => onEdit(addr)}
                  >
                    Sửa
                  </Button>
                  <button
                    type="button"
                    aria-label="Xóa địa chỉ"
                    onClick={() => onDelete(addr.id)}
                    className="w-8 h-8 rounded-xl border border-line bg-container hover:bg-danger-tint text-fg-muted hover:text-danger flex items-center justify-center transition-colors cursor-pointer"
                  >
                    <Trash2 className="w-3.5 h-3.5" />
                  </button>
                </div>
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
};
