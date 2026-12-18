import { apiClient } from './apiClient';
import {
  ApiResponse,
  CartItem,
  Store,
  StoreAvailabilityWithDistance,
  StoreInventory,
} from '@/types/models';
import { calculateHaversineDistanceKm } from '@/utils/geoDistance';

function unwrapApiData<T>(payload: ApiResponse<T> | T): T {
  if (
    payload &&
    typeof payload === 'object' &&
    'data' in payload &&
    'status' in payload
  ) {
    return (payload as ApiResponse<T>).data;
  }
  return payload as T;
}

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

  /**
   * Kiểm tra cửa hàng gần nhất có đủ toàn bộ sản phẩm trong Giỏ hàng của khách từ dữ liệu thật
   */
  async findStoresForCartItems(
    userLat: number,
    userLng: number,
    cartItems: CartItem[],
    cachedStores?: Store[],
    cachedInventories?: StoreInventory[]
  ): Promise<
    Array<{
      store: Store;
      distanceKm: number;
      canFulfillAllItems: boolean;
      matchedItemsCount: number;
      totalItemsCount: number;
      missingSkuNames: string[];
    }>
  > {
    try {
      const [stores, inventories] = await Promise.all([
        cachedStores && cachedStores.length > 0
          ? Promise.resolve(cachedStores)
          : this.getAllStores(),
        cachedInventories && cachedInventories.length > 0
          ? Promise.resolve(cachedInventories)
          : this.getInventoriesByStore(),
      ]);

      return stores
        .filter((s) => s.isActive)
        .map((store) => {
          const distanceKm = calculateHaversineDistanceKm(
            userLat,
            userLng,
            store.latitude,
            store.longitude
          );
          const missingSkuNames: string[] = [];
          let matchedItemsCount = 0;

          for (const item of cartItems) {
            const inv = inventories.find(
              (i) => i.storeId === store.id && i.skuId === item.skuId
            );
            if (inv && inv.availableQuantity >= item.quantity) {
              matchedItemsCount++;
            } else {
              missingSkuNames.push(`${item.productName} (${item.skuName})`);
            }
          }

          return {
            store,
            distanceKm,
            canFulfillAllItems: missingSkuNames.length === 0,
            matchedItemsCount,
            totalItemsCount: cartItems.length,
            missingSkuNames,
          };
        })
        .sort((a, b) => a.distanceKm - b.distanceKm);
    } catch (err) {
      console.warn('[storeLocatorService] Lỗi kiểm tra tồn kho giỏ hàng:', err);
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
