import React from 'react';
import { BookMarked, Compass, Loader2, MapPin, Navigation } from 'lucide-react';
import { UserAddress } from '@/types/models';
import { Input, Textarea } from '@/components/ui/Input';
import { Button } from '@/components/ui/Button';

interface ShippingAddressSelectorProps {
  savedAddresses: UserAddress[];
  addressMode: 'SAVED' | 'NEW';
  onAddressModeChange: (mode: 'SAVED' | 'NEW') => void;
  selectedAddressId?: number;
  onSelectAddressId: (id: number) => void;
  recipientName: string;
  onRecipientNameChange: (val: string) => void;
  recipientPhone: string;
  onRecipientPhoneChange: (val: string) => void;
  province: string;
  onProvinceChange: (val: string) => void;
  district: string;
  onDistrictChange: (val: string) => void;
  ward: string;
  onWardChange: (val: string) => void;
  streetAddress: string;
  onStreetAddressChange: (val: string) => void;
  saveToAddressBook: boolean;
  onSaveToAddressBookChange: (checked: boolean) => void;
  orderNote: string;
  onOrderNoteChange: (val: string) => void;
  geocodingBusy: boolean;
  onGeocodeAddress: () => void;
  isLocating: boolean;
  onDetectBrowserGps: () => void;
}

export const ShippingAddressSelector: React.FC<ShippingAddressSelectorProps> = ({
  savedAddresses,
  addressMode,
  onAddressModeChange,
  selectedAddressId,
  onSelectAddressId,
  recipientName,
  onRecipientNameChange,
  recipientPhone,
  onRecipientPhoneChange,
  province,
  onProvinceChange,
  district,
  onDistrictChange,
  ward,
  onWardChange,
  streetAddress,
  onStreetAddressChange,
  saveToAddressBook,
  onSaveToAddressBookChange,
  orderNote,
  onOrderNoteChange,
  geocodingBusy,
  onGeocodeAddress,
  isLocating,
  onDetectBrowserGps,
}) => {
  return (
    <div className="rounded-3xl border border-line bg-container p-5 space-y-4 shadow-sm">
      <div className="flex items-center justify-between gap-2 flex-wrap">
        <h3 className="m-0 text-subsection font-bold text-fg flex items-center gap-2">
          <MapPin className="w-4 h-4 text-accent-strong" />
          <span>Thông tin nhận hàng</span>
        </h3>

        {savedAddresses.length > 0 && (
          <div className="inline-flex p-1 rounded-xl bg-muted border border-line gap-1">
            <button
              type="button"
              onClick={() => onAddressModeChange('SAVED')}
              className={`px-3 py-1 rounded-lg text-[12px] font-semibold cursor-pointer ${
                addressMode === 'SAVED'
                  ? 'bg-container text-fg shadow-xs'
                  : 'text-fg-muted hover:text-fg'
              }`}
            >
              Sổ địa chỉ ({savedAddresses.length})
            </button>
            <button
              type="button"
              onClick={() => onAddressModeChange('NEW')}
              className={`px-3 py-1 rounded-lg text-[12px] font-semibold cursor-pointer ${
                addressMode === 'NEW'
                  ? 'bg-container text-fg shadow-xs'
                  : 'text-fg-muted hover:text-fg'
              }`}
            >
              Nhập địa chỉ mới
            </button>
          </div>
        )}
      </div>

      {addressMode === 'SAVED' && savedAddresses.length > 0 ? (
        <div className="space-y-2.5">
          {savedAddresses.map((addr) => {
            const active = selectedAddressId === addr.id;
            return (
              <label
                key={addr.id}
                className={`block p-3.5 rounded-2xl border transition-all cursor-pointer ${
                  active
                    ? 'border-fg bg-accent-tint/50'
                    : 'border-line bg-muted/30 hover:bg-container'
                }`}
              >
                <div className="flex items-start gap-3">
                  <input
                    type="radio"
                    name="savedAddress"
                    checked={active}
                    onChange={() => onSelectAddressId(addr.id)}
                    className="mt-1 accent-emerald-600 cursor-pointer"
                  />
                  <div className="min-w-0 flex-1 text-caption">
                    <div className="flex items-center gap-2 flex-wrap">
                      <span className="font-bold text-fg">
                        {addr.recipientName}
                      </span>
                      <span className="mono text-fg-muted">
                        {addr.recipientPhone}
                      </span>
                      <span className="px-2 py-0.5 rounded-md bg-container border border-line text-[11px] font-semibold text-fg-muted">
                        {addr.label}
                      </span>
                      {addr.isDefault && (
                        <span className="px-2 py-0.5 rounded-md bg-accent text-on-accent text-[10px] font-bold">
                          Mặc định
                        </span>
                      )}
                    </div>
                    <div className="text-fg-muted mt-1">
                      {addr.fullAddress ||
                        `${addr.streetAddress}, ${addr.ward}, ${addr.district}, ${addr.province}`}
                    </div>
                  </div>
                </div>
              </label>
            );
          })}
        </div>
      ) : (
        <div className="space-y-3.5">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Input
              label="Họ và tên người nhận"
              required
              value={recipientName}
              onChange={(e) => onRecipientNameChange(e.target.value)}
              placeholder="Nguyễn Văn A"
            />
            <Input
              label="Số điện thoại liên hệ"
              required
              maxLength={10}
              value={recipientPhone}
              onChange={(e) =>
                onRecipientPhoneChange(e.target.value.replace(/\D/g, ''))
              }
              placeholder="0901234567"
            />
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <Input
              label="Tỉnh / Thành phố"
              required
              value={province}
              onChange={(e) => onProvinceChange(e.target.value)}
              placeholder="TP. Hồ Chí Minh"
            />
            <Input
              label="Quận / Huyện"
              required
              value={district}
              onChange={(e) => onDistrictChange(e.target.value)}
              placeholder="Quận 1"
            />
            <Input
              label="Phường / Xã"
              required
              value={ward}
              onChange={(e) => onWardChange(e.target.value)}
              placeholder="Phường Bến Nghé"
            />
          </div>

          <Input
            label="Số nhà, tên đường"
            required
            value={streetAddress}
            onChange={(e) => onStreetAddressChange(e.target.value)}
            placeholder="Ví dụ: 123 Lê Lợi"
          />

          <div className="flex flex-wrap items-center justify-between gap-2 pt-1">
            <div className="flex flex-wrap items-center gap-2">
              <Button
                variant="secondary"
                size="sm"
                onClick={onGeocodeAddress}
                disabled={geocodingBusy}
                leftIcon={
                  geocodingBusy ? (
                    <Loader2 className="w-3.5 h-3.5 animate-spin" />
                  ) : (
                    <Compass className="w-3.5 h-3.5 text-accent-strong" />
                  )
                }
              >
                Cập nhật cửa hàng gần địa chỉ này
              </Button>

              <Button
                variant="ghost"
                size="sm"
                onClick={onDetectBrowserGps}
                disabled={isLocating}
                leftIcon={<Navigation className="w-3.5 h-3.5 text-accent-strong" />}
              >
                {isLocating ? 'Đang định vị...' : 'Dùng vị trí hiện tại'}
              </Button>
            </div>

            <label className="inline-flex items-center gap-2 text-caption font-medium text-fg cursor-pointer">
              <input
                type="checkbox"
                checked={saveToAddressBook}
                onChange={(e) => onSaveToAddressBookChange(e.target.checked)}
                className="w-4 h-4 rounded accent-emerald-600 cursor-pointer"
              />
              <BookMarked className="w-3.5 h-3.5 text-fg-muted" />
              <span>Lưu vào sổ địa chỉ cho lần mua sau</span>
            </label>
          </div>
        </div>
      )}

      <Textarea
        label="Ghi chú giao hàng (không bắt buộc)"
        rows={2}
        value={orderNote}
        onChange={(e) => onOrderNoteChange(e.target.value)}
        placeholder="Ví dụ: Giao trong giờ hành chính, gọi trước khi đến..."
      />
    </div>
  );
};
