import React from 'react';
import { WarrantyLookupSection } from '@/components/warranty/WarrantyLookupSection';

export const AdminWarrantyPage: React.FC = () => {
  return (
    <WarrantyLookupSection
      title="Tra cứu thông tin bảo hành toàn chuỗi"
      subtitle="Kiểm tra chứng nhận bảo hành điện tử, cửa hàng bán ra và lịch sử đổi máy theo mã IMEI hoặc đơn hàng."
    />
  );
};
