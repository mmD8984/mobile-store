import React, { useEffect, useState } from 'react';
import { AlertCircle, Compass, Loader2 } from 'lucide-react';
import { Store } from '@/types/models';
import { geocodingService } from '@/services/geocodingService';
import { getApiErrorMessage } from '@/services/apiClient';
import { useUiStore } from '@/store/useUiStore';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/Input';

interface StoreFormModalProps {
  isOpen: boolean;
  editingStore: Store | null;
  isBusy: boolean;
  error: string | null;
  onClose: () => void;
  onSubmit: (payload: any) => Promise<boolean>;
}

export const StoreFormModal: React.FC<StoreFormModalProps> = ({
  isOpen,
  editingStore,
  isBusy,
  error,
  onClose,
  onSubmit,
}) => {
  const showToast = useUiStore((s) => s.showToast);

  const [code, setCode] = useState('');
  const [name, setName] = useState('');
  const [province, setProvince] = useState('TP. Hồ Chí Minh');
  const [district, setDistrict] = useState('Quận 1');
  const [ward, setWard] = useState('Phường Bến Nghé');
  const [address, setAddress] = useState('');
  const [hotline, setHotline] = useState('0909123456');
  const [openTime, setOpenTime] = useState('08:00');
  const [closeTime, setCloseTime] = useState('21:30');
  const [latitude, setLatitude] = useState(10.7756);
  const [longitude, setLongitude] = useState(106.7004);
  const [isMainStore, setIsMainStore] = useState(false);
  const [geoBusy, setGeoBusy] = useState(false);

  useEffect(() => {
    if (editingStore) {
      setCode(editingStore.code);
      setName(editingStore.name);
      setProvince(editingStore.province);
      setDistrict(editingStore.district);
      setWard(editingStore.ward || '');
      setAddress(editingStore.address);
      setHotline(editingStore.hotline);
      setOpenTime(editingStore.openTime);
      setCloseTime(editingStore.closeTime);
      setLatitude(editingStore.latitude);
      setLongitude(editingStore.longitude);
      setIsMainStore(editingStore.isMainStore);
    } else {
      setCode('');
      setName('');
      setProvince('TP. Hồ Chí Minh');
      setDistrict('Quận 1');
      setWard('Phường Bến Nghé');
      setAddress('');
      setHotline('0909123456');
      setOpenTime('08:00');
      setCloseTime('21:30');
      setLatitude(10.7756);
      setLongitude(106.7004);
      setIsMainStore(false);
    }
  }, [editingStore, isOpen]);

  const handleGeocode = async () => {
    const query = [address, ward, district, province].filter(Boolean).join(', ');
    if (query.length < 5) return;
    setGeoBusy(true);
    try {
      const geo = await geocodingService.forwardGeocode(query);
      setLatitude(Number(geo.latitude.toFixed(6)));
      setLongitude(Number(geo.longitude.toFixed(6)));
      showToast('Đã xác định vị trí cửa hàng trên bản đồ.', 'info');
    } catch (err) {
      showToast(getApiErrorMessage(err), 'warning');
    } finally {
      setGeoBusy(false);
    }
  };

  const handleSave = async () => {
    if (!code.trim() || !name.trim() || !address.trim()) return;
    const ok = await onSubmit({
      code: code.trim().toUpperCase(),
      name: name.trim(),
      province: province.trim(),
      district: district.trim(),
      ward: ward.trim(),
      address: address.trim(),
      hotline: hotline.trim(),
      openTime,
      closeTime,
      latitude,
      longitude,
      isMainStore,
      canFulfillOnline: true,
      canClickAndCollect: true,
      isActive: editingStore ? editingStore.isActive : true,
    });
    if (ok) onClose();
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title={editingStore ? 'Cập nhật thông tin cửa hàng' : 'Thêm cửa hàng mới'}
      size="lg"
      footer={
        <>
          <Button variant="outline" onClick={onClose} disabled={isBusy}>
            Hủy
          </Button>
          <Button
            variant="primary"
            isLoading={isBusy}
            disabled={!code.trim() || !name.trim() || !address.trim()}
            onClick={handleSave}
          >
            Lưu cửa hàng
          </Button>
        </>
      }
    >
      <div className="space-y-3.5">
        {error && (
          <div className="p-3 rounded-2xl bg-danger-tint border border-danger/30 text-danger flex items-start gap-2">
            <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
            <span>{error}</span>
          </div>
        )}

        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <Input
            label="Mã cửa hàng"
            required
            value={code}
            onChange={(e) => setCode(e.target.value)}
            placeholder="SR-HCM-Q7"
          />
          <Input
            label="Tên cửa hàng"
            required
            value={name}
            onChange={(e) => setName(e.target.value)}
            placeholder="MobileStore Quận 7"
            wrapperClassName="sm:col-span-2"
          />
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <Input
            label="Tỉnh / Thành phố"
            required
            value={province}
            onChange={(e) => setProvince(e.target.value)}
          />
          <Input
            label="Quận / Huyện"
            required
            value={district}
            onChange={(e) => setDistrict(e.target.value)}
          />
          <Input
            label="Phường / Xã"
            value={ward}
            onChange={(e) => setWard(e.target.value)}
          />
        </div>

        <Input
          label="Địa chỉ chi tiết"
          required
          value={address}
          onChange={(e) => setAddress(e.target.value)}
          placeholder="Số nhà, tên đường..."
        />

        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
          <Input
            label="Số điện thoại cửa hàng"
            required
            value={hotline}
            onChange={(e) => setHotline(e.target.value)}
          />
          <Input
            label="Giờ mở cửa"
            type="time"
            value={openTime}
            onChange={(e) => setOpenTime(e.target.value)}
          />
          <Input
            label="Giờ đóng cửa"
            type="time"
            value={closeTime}
            onChange={(e) => setCloseTime(e.target.value)}
          />
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 items-end">
          <Input
            label="Vĩ độ"
            type="number"
            step="0.0001"
            value={latitude}
            onChange={(e) => setLatitude(Number(e.target.value) || 0)}
          />
          <Input
            label="Kinh độ"
            type="number"
            step="0.0001"
            value={longitude}
            onChange={(e) => setLongitude(Number(e.target.value) || 0)}
          />
          <Button
            variant="secondary"
            onClick={handleGeocode}
            disabled={geoBusy}
            leftIcon={
              geoBusy ? (
                <Loader2 className="w-4 h-4 animate-spin" />
              ) : (
                <Compass className="w-4 h-4 text-accent-strong" />
              )
            }
          >
            Lấy vị trí tự động
          </Button>
        </div>

        <label className="inline-flex items-center gap-2 font-medium text-fg cursor-pointer pt-1">
          <input
            type="checkbox"
            checked={isMainStore}
            onChange={(e) => setIsMainStore(e.target.checked)}
            className="w-4 h-4 rounded accent-emerald-600"
          />
          <span>Đặt làm cửa hàng trung tâm của khu vực</span>
        </label>
      </div>
    </Modal>
  );
};
