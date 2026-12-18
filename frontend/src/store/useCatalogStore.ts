import { create } from 'zustand';
import {
  Brand,
  Category,
  Product,
  Store,
  StoreInventory,
} from '@/types/models';
import { productService } from '@/services/productService';
import { storeLocatorService } from '@/services/storeLocatorService';
import { getApiErrorMessage } from '@/services/apiClient';

interface CatalogState {
  products: Product[];
  categories: Category[];
  brands: Brand[];
  stores: Store[];
  inventories: StoreInventory[];
  isLoading: boolean;
  isLoaded: boolean;
  error: string | null;

  fetchCatalog: (force?: boolean) => Promise<void>;
  adjustLocalInventoryDelta: (inventoryId: number, delta: number) => void;
  addLocalStore: (store: Store) => void;
}

let inFlightPromise: Promise<void> | null = null;

export const useCatalogStore = create<CatalogState>((set, get) => ({
  products: [],
  categories: [],
  brands: [],
  stores: [],
  inventories: [],
  isLoading: false,
  isLoaded: false,
  error: null,

  fetchCatalog: async (force = false) => {
    const state = get();
    if (!force && state.isLoaded && state.products.length > 0) {
      return;
    }
    if (inFlightPromise && !force) {
      return inFlightPromise;
    }

    set({ isLoading: true, error: null });

    inFlightPromise = (async () => {
      try {
        const [products, categories, brands, stores, inventories] =
          await Promise.all([
            productService.getProducts(),
            productService.getCategories(),
            productService.getBrands(),
            storeLocatorService.getAllStores(),
            storeLocatorService.getInventoriesByStore(),
          ]);

        set({
          products,
          categories,
          brands,
          stores,
          inventories,
          isLoading: false,
          isLoaded: true,
          error: null,
        });
      } catch (err) {
        const message = getApiErrorMessage(
          err,
          'Không thể tải danh sách sản phẩm. Vui lòng thử lại.'
        );
        console.error('[useCatalogStore] Lỗi tải catalog từ API:', err);
        set({
          isLoading: false,
          isLoaded: true,
          error: message,
        });
      } finally {
        inFlightPromise = null;
      }
    })();

    return inFlightPromise;
  },

  adjustLocalInventoryDelta: (inventoryId, delta) =>
    set((state) => ({
      inventories: state.inventories.map((inv) => {
        if (inv.id !== inventoryId) return inv;
        const nextQty = Math.max(inv.reservedQuantity, inv.quantity + delta);
        return {
          ...inv,
          quantity: nextQty,
          availableQuantity: nextQty - inv.reservedQuantity,
        };
      }),
    })),

  addLocalStore: (store) =>
    set((state) => ({
      stores: [...state.stores, store],
    })),
}));
