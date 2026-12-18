import React, { useState } from 'react';
import { Modal } from '@/components/ui/Modal';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/Input';

interface SupplierFormModalProps {
  isOpen: boolean;
  onClose: () => void;
  onSubmit: (payload: {
    code: string;
    name: string;
    taxCode?: string;
    contactPerson?: string;
    phone?: string;
    address?: string;
  }) => Promise<boolean>;
}

export const SupplierFormModal: React.FC<SupplierFormModalProps> = ({
  isOpen,
  onClose,
  onSubmit,
}) => {
  const [code, setCode] = useState('');
  const [name, setName] = useState('');
  const [taxCode, setTaxCode] = useState('');
  const [contactPerson, setContactPerson] = useState('');
  const [phone, setPhone] = useState('');
  const [address, setAddress] = useState('');
  const [busy, setBusy] = useState(false);

  const handleSave = async () => {
    if (!code.trim() || !name.trim()) return;
    setBusy(true);
    const ok = await onSubmit({
      code: code.trim().toUpperCase(),
      name: name.trim(),
      taxCode: taxCode.trim() || undefined,
      contactPerson: contactPerson.trim() || undefined,
      phone: phone.trim() || undefined,
      address: address.trim() || undefined,
    });
    setBusy(false);
    if (ok) {
      setCode('');
      setName('');
      setTaxCode('');
      setContactPerson('');
      setPhone('');
      setAddress('');
      onClose();
    }
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title="Thêm nhà cung cấp mới"
      size="md"
      footer={
        <>
          <Button variant="outline" onClick={onClose} disabled={busy}>
            Hủy
          </Button>
          <Button
            variant="primary"
            isLoading={busy}
            disabled={!code.trim() || !name.trim()}
            onClick={handleSave}
          >
            Lưu nhà cung cấp
          </Button>
        </>
      }
    >
      <div className="space-y-3.5">
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <Input
            label="Mã nhà cung cấp"
            required
            value={code}
            onChange={(e) => setCode(e.target.value)}
            placeholder="Ví dụ: NCC-APPLE"
          />
          <Input
            label="Mã số thuế"
            value={taxCode}
            onChange={(e) => setTaxCode(e.target.value)}
            placeholder="030..."
          />
        </div>
        <Input
          label="Tên nhà cung cấp"
          required
          value={name}
          onChange={(e) => setName(e.target.value)}
          placeholder="Công ty Phân phối Chính hãng..."
        />
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <Input
            label="Người liên hệ"
            value={contactPerson}
            onChange={(e) => setContactPerson(e.target.value)}
          />
          <Input
            label="Số điện thoại"
            value={phone}
            onChange={(e) => setPhone(e.target.value)}
          />
        </div>
        <Input
          label="Địa chỉ"
          value={address}
          onChange={(e) => setAddress(e.target.value)}
        />
      </div>
    </Modal>
  );
};
