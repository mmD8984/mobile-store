import { create } from 'zustand';
import { CartBundle, CartItem } from '@/types/models';
import { OrderChannel } from '@/types/enums';
import { cartService } from '@/services/cartService';

interface CartState {
  items: CartItem[];
  orderChannel: OrderChannel;
  selectedStoreId: number | null;
  isSyncing: boolean;
  syncError: string | null;

  applyBundle: (bundle: CartBundle) => void;
  fetchCart: () => Promise<void>;
  addItem: (item: Omit<CartItem, 'selected'>, qty?: number) => Promise<boolean>;
  addComboBundle: (mainSkuId: number, mainQuantity: number, comboIds: number[]) => Promise<void>;
  updateQuantity: (skuId: number, quantity: number, cartItemId?: number) => Promise<void>;
  toggleSelectItem: (skuId: number, selected: boolean, cartItemId?: number) => Promise<void>;
  toggleSelectAll: (selected: boolean) => Promise<void>;
  selectOnlySkuSubset: (skuIds: number[]) => Promise<void>;
  removeItem: (skuId: number, cartItemId?: number) => Promise<void>;
  removeBatch: (skuIds: number[]) => Promise<void>;
  setOrderChannel: (channel: OrderChannel) => void;
  setSelectedStoreId: (storeId: number | null) => void;
  clearCart: () => Promise<void>;
  resetLocalCart: () => void;
  getSubtotal: () => number;
  getTotalItemsCount: () => number;
}

export const useCartStore = create<CartState>((set, get) => ({
  items: [],
  orderChannel: 'DELIVERY',
  selectedStoreId: null,
  isSyncing: false,
  syncError: null,

  applyBundle: (bundle) => {
    set({
      items: bundle?.items ?? [],
      isSyncing: false,
      syncError: null,
    });
  },

  fetchCart: async () => {
    const token = localStorage.getItem('auth_token');
    if (!token) {
      set({ items: [], isSyncing: false });
      return;
    }
    set({ isSyncing: true, syncError: null });
    try {
      const bundle = await cartService.getMyCart();
      set({ items: bundle?.items ?? [], isSyncing: false, syncError: null });
    } catch (err) {
      console.warn('[useCartStore] Lỗi đồng bộ giỏ hàng:', err);
      set({ isSyncing: false });
    }
  },

  addItem: async (item, qty = 1) => {
    const token = localStorage.getItem('auth_token');
    if (!token) {
      return false;
    }
    set({ isSyncing: true, syncError: null });
    try {
      const bundle = await cartService.addItem(item.skuId, qty, item.crossSellComboId ?? undefined);
      set({ items: bundle.items ?? [], isSyncing: false, syncError: null });
      return true;
    } catch (err) {
      set({ isSyncing: false });
      throw err;
    }
  },

  addComboBundle: async (mainSkuId, mainQuantity, comboIds) => {
    set({ isSyncing: true, syncError: null });
    try {
      const bundle = await cartService.addComboBundle({ mainSkuId, mainQuantity, comboIds });
      set({ items: bundle.items ?? [], isSyncing: false, syncError: null });
    } catch (err) {
      set({ isSyncing: false });
      throw err;
    }
  },

  updateQuantity: async (skuId, quantity, cartItemId) => {
    const nextQty = Math.max(1, quantity);
    const prevItems = get().items;
    try {
      const bundle = cartItemId
        ? await cartService.updateRowQuantity(cartItemId, nextQty)
        : await cartService.updateQuantity(skuId, nextQty);
      set({ items: bundle.items ?? [] });
    } catch (err) {
      set({ items: prevItems });
      throw err;
    }
  },

  toggleSelectItem: async (skuId, selected, cartItemId) => {
    const prevItems = get().items;
    try {
      const bundle = cartItemId
        ? await cartService.toggleSelectRow(cartItemId, selected)
        : await cartService.toggleSelectItem(skuId, selected);
      set({ items: bundle.items ?? [] });
    } catch (err) {
      set({ items: prevItems });
      throw err;
    }
  },

  toggleSelectAll: async (selected) => {
    const prevItems = get().items;
    set({ items: prevItems.map((i) => ({ ...i, selected })) });
    try {
      const bundle = await cartService.toggleSelectAll(selected);
      set({ items: bundle.items ?? [] });
    } catch (err) {
      set({ items: prevItems });
      throw err;
    }
  },

  selectOnlySkuSubset: async (skuIds) => {
    const skuSet = new Set(skuIds);
    const prevItems = get().items;
    set({
      items: prevItems.map((i) => ({ ...i, selected: skuSet.has(i.skuId) })),
    });
    try {
      const bundle = await cartService.selectOnlySkuSubset(skuIds);
      set({ items: bundle.items ?? [] });
    } catch (err) {
      set({ items: prevItems });
      throw err;
    }
  },

  removeItem: async (skuId, cartItemId) => {
    const prevItems = get().items;
    try {
      const bundle = cartItemId
        ? await cartService.removeItemRow(cartItemId)
        : await cartService.removeItem(skuId);
      set({ items: bundle.items ?? [] });
    } catch (err) {
      set({ items: prevItems });
      throw err;
    }
  },

  removeBatch: async (skuIds) => {
    const skuSet = new Set(skuIds);
    const prevItems = get().items;
    set({ items: prevItems.filter((i) => !skuSet.has(i.skuId)) });
    try {
      const bundle = await cartService.removeBatch(skuIds);
      set({ items: bundle.items ?? [] });
    } catch (err) {
      set({ items: prevItems });
      throw err;
    }
  },

  setOrderChannel: (orderChannel) => set({ orderChannel }),

  setSelectedStoreId: (selectedStoreId) => set({ selectedStoreId }),

  clearCart: async () => {
    const token = localStorage.getItem('auth_token');
    set({ items: [] });
    if (token) {
      try {
        const bundle = await cartService.clearCart();
        set({ items: bundle?.items ?? [] });
      } catch (err) {
        console.warn('[useCartStore] Lỗi làm trống giỏ hàng:', err);
      }
    }
  },

  resetLocalCart: () => set({ items: [], selectedStoreId: null, syncError: null }),

  getSubtotal: () =>
    get()
      .items.filter((i) => i.selected)
      .reduce((sum, i) => sum + (i.lineSubtotal ?? i.unitPrice * i.quantity), 0),

  getTotalItemsCount: () =>
    get().items.reduce((sum, i) => sum + i.quantity, 0),
}));
