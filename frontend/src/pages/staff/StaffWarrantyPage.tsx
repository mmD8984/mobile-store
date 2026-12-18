import React from 'react';
import { WarrantyLookupSection } from '@/components/warranty/WarrantyLookupSection';

export const StaffWarrantyPage: React.FC = () => {
  return (
    <WarrantyLookupSection
      title="Tra cứu bảo hành cho khách hàng"
      subtitle="Kiểm tra nhanh trạng thái bảo hành điện tử theo mã IMEI 15 chữ số hoặc theo số điện thoại kèm mã đơn hàng."
    />
  );
};
