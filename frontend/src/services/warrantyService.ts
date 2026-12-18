import { apiClient } from './apiClient';
import { ApiResponse, WarrantyRecord } from '@/types/models';

export const warrantyService = {
  async lookupByImei(imei: string): Promise<WarrantyRecord[]> {
    const res = await apiClient.get<ApiResponse<WarrantyRecord[]>>('/warranty/lookup', {
      params: { imei: imei.trim() },
    });
    return res.data.data ?? [];
  },

  async lookupByPhoneAndOrderCode(phone: string, orderCode: string): Promise<WarrantyRecord[]> {
    const res = await apiClient.get<ApiResponse<WarrantyRecord[]>>('/warranty/lookup', {
      params: {
        phone: phone.trim(),
        orderCode: orderCode.trim(),
      },
    });
    return res.data.data ?? [];
  },
};
