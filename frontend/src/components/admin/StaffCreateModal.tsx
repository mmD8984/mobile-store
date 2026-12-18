import React, { useEffect, useState } from 'react';
import { AlertCircle } from 'lucide-react';
import { Store } from '@/types/models';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { Input, Select } from '@/components/ui/Input';

interface StaffCreateModalProps {
  isOpen: boolean;
  stores: Store[];
  isBusy: boolean;
  error: string | null;
  onClose: () => void;
  onSubmit: (payload: {
    fullName: string;
    employeeCode: string;
    jobTitle: string;
    role: 'STAFF' | 'ADMIN';
    loginMethod: 'PHONE' | 'GOOGLE';
    phoneNumber?: string;
    email?: string;
    storeId?: number;
    assignmentReason?: string;
  }) => Promise<boolean>;
}

export const StaffCreateModal: React.FC<StaffCreateModalProps> = ({
  isOpen,
  stores,
  isBusy,
  error,
  onClose,
  onSubmit,
}) => {
  const [fullName, setFullName] = useState('');
  const [employeeCode, setEmployeeCode] = useState('');
  const [jobTitle, setJobTitle] = useState('Nhân viên bán hàng & kho');
  const [role, setRole] = useState<'STAFF' | 'ADMIN'>('STAFF');
  const [loginMethod, setLoginMethod] = useState<'PHONE' | 'GOOGLE'>('PHONE');
  const [phoneNumber, setPhoneNumber] = useState('');
  const [email, setEmail] = useState('');
  const [storeId, setStoreId] = useState<number>(stores[0]?.id || 1);

  useEffect(() => {
    if (stores.length > 0 && !storeId) {
      setStoreId(stores[0].id);
    }
  }, [stores, storeId]);

  const handleSave = async () => {
    if (!fullName.trim() || !employeeCode.trim()) return;
    const ok = await onSubmit({
      fullName: fullName.trim(),
      employeeCode: employeeCode.trim().toUpperCase(),
      jobTitle: jobTitle.trim(),
      role,
      loginMethod,
      phoneNumber: loginMethod === 'PHONE' ? phoneNumber.trim() : undefined,
      email: loginMethod === 'GOOGLE' ? email.trim() : undefined,
      storeId: role === 'STAFF' ? storeId : undefined,
      assignmentReason: 'Phân công công tác ban đầu',
    });
    if (ok) {
      setFullName('');
      setEmployeeCode('');
      setPhoneNumber('');
      setEmail('');
      onClose();
    }
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title="Cấp tài khoản nhân sự mới"
      size="md"
      footer={
        <>
          <Button variant="outline" onClick={onClose} disabled={isBusy}>
            Hủy
          </Button>
          <Button
            variant="primary"
            isLoading={isBusy}
            disabled={!fullName.trim() || !employeeCode.trim()}
            onClick={handleSave}
          >
            Tạo tài khoản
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

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <Input
            label="Mã nhân viên"
            required
            value={employeeCode}
            onChange={(e) => setEmployeeCode(e.target.value)}
            placeholder="NV-010"
          />
          <Select
            label="Vai trò"
            value={role}
            onChange={(e) => setRole(e.target.value as 'STAFF' | 'ADMIN')}
          >
            <option value="STAFF">Nhân viên cửa hàng</option>
            <option value="ADMIN">Quản trị viên</option>
          </Select>
        </div>

        <Input
          label="Họ và tên nhân sự"
          required
          value={fullName}
          onChange={(e) => setFullName(e.target.value)}
          placeholder="Nguyễn Văn B"
        />

        <Input
          label="Chức danh"
          required
          value={jobTitle}
          onChange={(e) => setJobTitle(e.target.value)}
        />

        {role === 'STAFF' && (
          <Select
            label="Cửa hàng làm việc"
            value={storeId}
            onChange={(e) => setStoreId(Number(e.target.value))}
          >
            {stores.map((s) => (
              <option key={s.id} value={s.id}>
                {s.name}
              </option>
            ))}
          </Select>
        )}

        <Select
          label="Hình thức đăng nhập"
          value={loginMethod}
          onChange={(e) => setLoginMethod(e.target.value as 'PHONE' | 'GOOGLE')}
        >
          <option value="PHONE">Số điện thoại nhận OTP</option>
          <option value="GOOGLE">Tài khoản Google</option>
        </Select>

        {loginMethod === 'PHONE' ? (
          <Input
            label="Số điện thoại đăng nhập"
            required
            maxLength={10}
            value={phoneNumber}
            onChange={(e) => setPhoneNumber(e.target.value.replace(/\D/g, ''))}
            placeholder="0902000010"
          />
        ) : (
          <Input
            label="Địa chỉ email Google"
            type="email"
            required
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            placeholder="nhanvien@gmail.com"
          />
        )}
      </div>
    </Modal>
  );
};
