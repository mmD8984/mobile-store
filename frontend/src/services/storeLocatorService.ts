import { apiClient, unwrapApiData } from './apiClient';
import {
  ApiResponse,
  Store,
  StoreAvailabilityWithDistance,
  StoreInventory,
} from '@/types/models';

export const storeLocatorService = {
  async getAllStores(): Promise<Store[]> {
    const res = await apiClient.get<ApiResponse<Store[]> | Store[]>('/stores');
    return unwrapApiData(res.data) ?? [];
  },

  async findStoresWithStockBySku(
    userLat: number,
    userLng: number,
    skuId?: number,
    requestedQty = 1
  ): Promise<StoreAvailabilityWithDistance[]> {
    try {
      const res = await apiClient.get<
        ApiResponse<StoreAvailabilityWithDistance[]> | StoreAvailabilityWithDistance[]
      >('/stores/nearest-available', {
        params: {
          lat: userLat,
          lng: userLng,
          ...(skuId !== undefined ? { skuId } : {}),
          qty: requestedQty,
        },
      });
      return unwrapApiData(res.data) ?? [];
    } catch (err) {
      console.warn('[storeLocatorService] Không thể gọi /stores/nearest-available:', err);
      return [];
    }
  },

  async getInventoriesByStore(storeId?: number): Promise<StoreInventory[]> {
    try {
      const res = await apiClient.get<
        ApiResponse<StoreInventory[]> | StoreInventory[]
      >('/inventories', {
        params: storeId !== undefined ? { storeId } : {},
      });
      return unwrapApiData(res.data) ?? [];
    } catch (err) {
      console.warn('[storeLocatorService] Lỗi lấy tồn kho /inventories:', err);
      return [];
    }
  },
};
