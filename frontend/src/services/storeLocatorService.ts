import { apiClient, unwrapApiData } from './apiClient';
import {
  ApiResponse,
  Store,
  StoreAvailabilityWithDistance,
  StoreInventory,
} from '@/types/models';

export const storeLocatorService = {
  /** Lấy danh sách tất cả cửa hàng đang hoạt động từ PostgreSQL */
  async getAllStores(): Promise<Store[]> {
    const res = await apiClient.get<ApiResponse<Store[]> | Store[]>('/stores');
    return unwrapApiData(res.data) ?? [];
  },

  /**
   * Tìm và sắp xếp các cửa hàng từ gần đến xa theo vị trí người dùng (Haversine SQL),
   * đồng thời kiểm tra tồn kho khả dụng (availableQuantity) của biến thể SKU khách cần mua.
   */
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

  /** Lấy danh sách tồn kho 2 lớp theo cửa hàng (hoặc toàn chuỗi) từ PostgreSQL */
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
