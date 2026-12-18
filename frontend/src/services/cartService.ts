import { apiClient } from './apiClient';
import { ApiResponse, CartBundle } from '@/types/models';

export const cartService = {
  async getMyCart(): Promise<CartBundle> {
    const res = await apiClient.get<ApiResponse<CartBundle>>('/cart');
    return res.data.data;
  },

  async addItem(skuId: number, quantity = 1, crossSellComboId?: number): Promise<CartBundle> {
    const res = await apiClient.post<ApiResponse<CartBundle>>('/cart/items', {
      skuId,
      quantity,
      crossSellComboId,
    });
    return res.data.data;
  },

  async addComboBundle(payload: {
    mainSkuId: number;
    mainQuantity: number;
    comboIds: number[];
  }): Promise<CartBundle> {
    const res = await apiClient.post<ApiResponse<CartBundle>>('/cart/items/combo', payload);
    return res.data.data;
  },

  async updateQuantity(skuId: number, quantity: number): Promise<CartBundle> {
    const res = await apiClient.put<ApiResponse<CartBundle>>(`/cart/items/${skuId}`, {
      quantity,
    });
    return res.data.data;
  },

  async updateRowQuantity(cartItemId: number, quantity: number): Promise<CartBundle> {
    const res = await apiClient.put<ApiResponse<CartBundle>>(`/cart/item-rows/${cartItemId}`, {
      quantity,
    });
    return res.data.data;
  },

  async toggleSelectItem(skuId: number, selected: boolean): Promise<CartBundle> {
    const res = await apiClient.patch<ApiResponse<CartBundle>>(`/cart/items/${skuId}/select`, {
      selected,
    });
    return res.data.data;
  },

  async toggleSelectRow(cartItemId: number, selected: boolean): Promise<CartBundle> {
    const res = await apiClient.patch<ApiResponse<CartBundle>>(`/cart/item-rows/${cartItemId}/select`, {
      selected,
    });
    return res.data.data;
  },

  async toggleSelectAll(selected: boolean): Promise<CartBundle> {
    const res = await apiClient.patch<ApiResponse<CartBundle>>('/cart/select-all', {
      selected,
    });
    return res.data.data;
  },

  async selectOnlySkuSubset(skuIds: number[]): Promise<CartBundle> {
    const res = await apiClient.post<ApiResponse<CartBundle>>('/cart/select-subset', {
      skuIds,
    });
    return res.data.data;
  },

  async removeItem(skuId: number): Promise<CartBundle> {
    const res = await apiClient.delete<ApiResponse<CartBundle>>(`/cart/items/${skuId}`);
    return res.data.data;
  },

  async removeItemRow(cartItemId: number): Promise<CartBundle> {
    const res = await apiClient.delete<ApiResponse<CartBundle>>(`/cart/item-rows/${cartItemId}`);
    return res.data.data;
  },

  async removeBatch(skuIds: number[]): Promise<CartBundle> {
    const res = await apiClient.post<ApiResponse<CartBundle>>('/cart/items/remove-batch', {
      skuIds,
    });
    return res.data.data;
  },

  async clearCart(): Promise<CartBundle> {
    const res = await apiClient.delete<ApiResponse<CartBundle>>('/cart');
    return res.data.data;
  },
};
