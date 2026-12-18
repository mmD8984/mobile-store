import React, { useEffect, useState } from 'react';
import { AlertCircle, Compass, Loader2 } from 'lucide-react';
import { UpsertAddressPayload } from '@/services/profileService';
import { geocodingService } from '@/services/geocodingService';
import { getApiErrorMessage } from '@/services/apiClient';
import { Modal } from '@/components/ui/Modal';
import { Input, Select } from '@/components/ui/Input';
import { Button } from '@/components/ui/Button';
import { useUiStore } from '@/store/useUiStore';

interface AddressFormModalProps {
  isOpen: boolean;
  isEditing: boolean;
  initialValues: UpsertAddressPayload;
  isSaving: boolean;
  error: string | null;
  onClose: () => void;
  onSubmit: (values: UpsertAddressPayload) => void;
}

export const AddressFormModal: React.FC<AddressFormModalProps> = ({
  isOpen,
  isEditing,
  initialValues,
  isSaving,
  error,
  onClose,
  onSubmit,
}) => {
  const showToast = useUiStore((s) => s.showToast);
  const [form, setForm] = useState<UpsertAddressPayload>(initialValues);
  const [geoBusy, setGeoBusy] = useState(false);
  const [localError, setLocalError] = useState<string | null>(null);

  useEffect(() => {
    setForm(initialValues);
    setLocalError(null);
  }, [initialValues, isOpen]);

  const handleGeocode = async () => {
    const query = [form.streetAddress, form.ward, form.district, form.province]
      .filter((x) => x && x.trim())
      .join(', ');
    if (query.length < 5) {
      setLocalError('Vui lòng nhập địa chỉ chi tiết trước khi xác định vị trí.');
      return;
    }
    setGeoBusy(true);
    setLocalError(null);
    try {
      const res = await geocodingService.forwardGeocode(query);
      setForm((prev) => ({
        ...prev,
        latitude: Number(res.latitude.toFixed(6)),
        longitude: Number(res.longitude.toFixed(6)),
      }));
      showToast('Đã xác định vị trí địa chỉ trên bản đồ.', 'info');
    } catch (err) {
      setLocalError(getApiErrorMessage(err));
    } finally {
      setGeoBusy(false);
    }
  };

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setLocalError(null);
    onSubmit(form);
  };

  const displayError = localError || error;

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title={isEditing ? 'Cập nhật địa chỉ nhận hàng' : 'Thêm địa chỉ nhận hàng'}
      size="md"
      footer={
        <>
          <Button variant="outline" onClick={onClose} disabled={isSaving}>
            Hủy
          </Button>
          <Button
            variant="primary"
            isLoading={isSaving}
            onClick={() => onSubmit(form)}
          >
            Lưu địa chỉ
          </Button>
        </>
      }
    >
      <form onSubmit={handleSubmit} className="space-y-3.5">
        {displayError && (
          <div className="p-3 rounded-2xl bg-danger-tint border border-danger/30 text-danger flex items-start gap-2">
            <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
            <span>{displayError}</span>
          </div>
        )}

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <Input
            label="Họ và tên người nhận"
            required
            value={form.recipientName}
            onChange={(e) =>
              setForm((prev) => ({ ...prev, recipientName: e.target.value }))
            }
            placeholder="Nguyễn Văn A"
          />
          <Input
            label="Số điện thoại người nhận"
            required
            maxLength={10}
            value={form.recipientPhone}
            onChange={(e) =>
              setForm((prev) => ({
                ...prev,
                recipientPhone: e.target.value.replace(/\D/g, ''),
              }))
            }
            placeholder="0901234567"
          />
        </div>

        <Select
          label="Loại địa chỉ"
          value={form.label || 'Nhà riêng'}
          onChange={(e) =>
            setForm((prev) => ({ ...prev, label: e.target.value }))
          }
        >
          <option value="Nhà riêng">Nhà riêng</option>
          <option value="Cơ quan / Văn phòng">Cơ quan / Văn phòng</option>
          <option value="Địa chỉ người thân">Địa chỉ người thân</option>
        </Select>

        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <Input
            label="Tỉnh / Thành phố"
            required
            value={form.province}
            onChange={(e) =>
              setForm((prev) => ({ ...prev, province: e.target.value }))
            }
          />
          <Input
            label="Quận / Huyện"
            required
            value={form.district}
            onChange={(e) =>
              setForm((prev) => ({ ...prev, district: e.target.value }))
            }
          />
          <Input
            label="Phường / Xã"
            required
            value={form.ward}
            onChange={(e) =>
              setForm((prev) => ({ ...prev, ward: e.target.value }))
            }
          />
        </div>

        <Input
          label="Số nhà, tên đường"
          required
          value={form.streetAddress}
          onChange={(e) =>
            setForm((prev) => ({ ...prev, streetAddress: e.target.value }))
          }
          placeholder="Ví dụ: 123 Lê Lợi"
        />

        <div className="flex items-center justify-between gap-2 flex-wrap pt-1">
          <Button
            variant="secondary"
            size="sm"
            onClick={handleGeocode}
            disabled={geoBusy}
            leftIcon={
              geoBusy ? (
                <Loader2 className="w-3.5 h-3.5 animate-spin" />
              ) : (
                <Compass className="w-3.5 h-3.5 text-accent-strong" />
              )
            }
          >
            Xác định vị trí trên bản đồ
          </Button>

          <label className="inline-flex items-center gap-2 font-medium text-fg cursor-pointer">
            <input
              type="checkbox"
              checked={Boolean(form.isDefault)}
              onChange={(e) =>
                setForm((prev) => ({ ...prev, isDefault: e.target.checked }))
              }
              className="w-4 h-4 rounded accent-emerald-600 cursor-pointer"
            />
            <span>Đặt làm địa chỉ mặc định</span>
          </label>
        </div>
      </form>
    </Modal>
  );
};
