import { apiClient } from './apiClient';
import {
  ApiResponse,
  Brand,
  Category,
  CrossSellComboItem,
  DeviceModelItem,
  Product,
  ProductReview,
} from '@/types/models';
import { ProductType } from '@/types/enums';

export interface ProductFilterParams {
  keyword?: string;
  productType?: ProductType | 'ALL';
  brandName?: string;
  categorySlug?: string;
  minPrice?: number;
  maxPrice?: number;
  inStock?: boolean;
  deviceModelSlug?: string;
  specFilters?: Record<string, string>;
  sortBy?: 'DEFAULT' | 'PRICE_ASC' | 'PRICE_DESC' | 'DISCOUNT_DESC' | 'RATING_DESC' | 'NEWEST';
}

export interface PagedProductResponse {
  items: Product[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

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

function buildQueryMap(params?: ProductFilterParams): Record<string, string | number | boolean> {
  const cleanParams: Record<string, string | number | boolean> = {};
  if (!params) return cleanParams;
  if (params.keyword?.trim()) cleanParams.keyword = params.keyword.trim();
  if (params.productType && params.productType !== 'ALL') {
    cleanParams.productType = params.productType;
  }
  if (params.brandName && params.brandName !== 'ALL') {
    cleanParams.brandName = params.brandName;
  }
  if (params.categorySlug && params.categorySlug !== 'ALL') {
    cleanParams.categorySlug = params.categorySlug;
  }
  if (params.minPrice !== undefined) cleanParams.minPrice = params.minPrice;
  if (params.maxPrice !== undefined) cleanParams.maxPrice = params.maxPrice;
  if (params.inStock !== undefined) cleanParams.inStock = params.inStock;
  if (params.deviceModelSlug && params.deviceModelSlug !== 'ALL') {
    cleanParams.deviceModelSlug = params.deviceModelSlug;
  }
  if (params.sortBy && params.sortBy !== 'DEFAULT') {
    cleanParams.sortBy = params.sortBy;
  }
  if (params.specFilters) {
    for (const [k, v] of Object.entries(params.specFilters)) {
      if (v !== undefined && v !== null && String(v).trim() !== '') {
        cleanParams[`spec_${k}`] = String(v).trim();
      }
    }
  }
  return cleanParams;
}

export const productService = {
  async getProducts(params?: ProductFilterParams): Promise<Product[]> {
    const res = await apiClient.get<ApiResponse<Product[]> | Product[]>('/products', {
      params: buildQueryMap(params),
    });
    return unwrapApiData(res.data) ?? [];
  },

  async getProductsPaged(
    params: ProductFilterParams & { page?: number; size?: number }
  ): Promise<PagedProductResponse> {
    const cleanParams: Record<string, string | number | boolean> = {
      ...buildQueryMap(params),
      page: params.page ?? 1,
      size: params.size ?? 16,
    };
    const res = await apiClient.get<ApiResponse<PagedProductResponse>>('/products/paged', {
      params: cleanParams,
    });
    return unwrapApiData(res.data);
  },

  async getProductBySlugOrId(idOrSlug: string): Promise<Product | undefined> {
    try {
      const res = await apiClient.get<ApiResponse<Product> | Product>(
        `/products/${encodeURIComponent(idOrSlug)}`
      );
      return unwrapApiData(res.data);
    } catch (err) {
      console.warn(`[productService] Không lấy được sản phẩm "${idOrSlug}" từ API:`, err);
      return undefined;
    }
  },

  async getCrossSellCombos(productId: number): Promise<CrossSellComboItem[]> {
    try {
      const res = await apiClient.get<ApiResponse<CrossSellComboItem[]>>(
        `/products/${productId}/cross-sell-combos`
      );
      return unwrapApiData(res.data) ?? [];
    } catch {
      return [];
    }
  },

  async getDeviceModels(brandSlug?: string): Promise<DeviceModelItem[]> {
    try {
      const res = await apiClient.get<ApiResponse<DeviceModelItem[]>>('/device-models', {
        params: brandSlug && brandSlug !== 'ALL' ? { brandSlug } : {},
      });
      return unwrapApiData(res.data) ?? [];
    } catch {
      return [];
    }
  },

  async getReviewsByProduct(productId: number): Promise<ProductReview[]> {
    try {
      const res = await apiClient.get<ApiResponse<ProductReview[]> | ProductReview[]>(
        `/products/${productId}/reviews`
      );
      return unwrapApiData(res.data) ?? [];
    } catch {
      return [];
    }
  },

  async getCategories(): Promise<Category[]> {
    const res = await apiClient.get<ApiResponse<Category[]> | Category[]>('/categories');
    return unwrapApiData(res.data) ?? [];
  },

  async getBrands(): Promise<Brand[]> {
    const res = await apiClient.get<ApiResponse<Brand[]> | Brand[]>('/brands');
    return unwrapApiData(res.data) ?? [];
  },
};
