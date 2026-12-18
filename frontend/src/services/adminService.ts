import { apiClient } from './apiClient';
import {
  ApiResponse,
  Brand,
  Category,
  Product,
  ProductSku,
  Store,
} from '@/types/models';

export interface StaffMember {
  id: number;
  fullName: string;
  employeeCode: string;
  jobTitle: string;
  role: 'STAFF' | 'ADMIN';
  loginMethod: 'PHONE' | 'GOOGLE';
  phoneNumber?: string | null;
  email?: string | null;
  storeId?: number | null;
  storeCode?: string | null;
  storeName?: string | null;
  status: 'ACTIVE' | 'LOCKED' | 'INACTIVE';
  lastLoginAt?: string | null;
  createdAt: string;
}

export interface StaffAssignmentHistory {
  id: number;
  staffUserId: number;
  staffName: string;
  employeeCode?: string;
  fromStoreId?: number | null;
  fromStoreName: string;
  toStoreId: number;
  toStoreName: string;
  assignedByAdminId: number;
  assignedByAdminName: string;
  reason?: string;
  assignedAt: string;
}

export const adminService = {
  // --- CN 08: Categories & Brands ---
  async getCategories(keyword?: string): Promise<Category[]> {
    const res = await apiClient.get<ApiResponse<Category[]>>('/admin/categories', {
      params: keyword?.trim() ? { keyword: keyword.trim() } : {},
    });
    return res.data.data ?? [];
  },

  async createCategory(payload: {
    parentId?: number | null;
    name: string;
    slug?: string;
    description?: string;
    iconUrl?: string;
    specFilterTemplate?: Array<{
      key: string;
      label: string;
      values: Array<string | number | boolean>;
    }>;
    displayOrder?: number;
    isActive?: boolean;
  }): Promise<Category> {
    const res = await apiClient.post<ApiResponse<Category>>('/admin/categories', payload);
    return res.data.data;
  },

  async updateCategory(
    id: number,
    payload: {
      parentId?: number | null;
      name: string;
      slug?: string;
      description?: string;
      iconUrl?: string;
      specFilterTemplate?: Array<{
        key: string;
        label: string;
        values: Array<string | number | boolean>;
      }>;
      displayOrder?: number;
      isActive?: boolean;
    }
  ): Promise<Category> {
    const res = await apiClient.put<ApiResponse<Category>>(`/admin/categories/${id}`, payload);
    return res.data.data;
  },

  async toggleCategoryVisibility(id: number, isActive: boolean): Promise<Category> {
    const res = await apiClient.patch<ApiResponse<Category>>(
      `/admin/categories/${id}/visibility`,
      { isActive }
    );
    return res.data.data;
  },

  async deleteCategory(id: number): Promise<void> {
    await apiClient.delete(`/admin/categories/${id}`);
  },

  async getBrands(keyword?: string): Promise<Brand[]> {
    const res = await apiClient.get<ApiResponse<Brand[]>>('/admin/brands', {
      params: keyword?.trim() ? { keyword: keyword.trim() } : {},
    });
    return res.data.data ?? [];
  },

  async createBrand(payload: {
    name: string;
    slug?: string;
    logoUrl?: string;
    description?: string;
    displayOrder?: number;
    isActive?: boolean;
  }): Promise<Brand> {
    const res = await apiClient.post<ApiResponse<Brand>>('/admin/brands', payload);
    return res.data.data;
  },

  async updateBrand(
    id: number,
    payload: {
      name: string;
      slug?: string;
      logoUrl?: string;
      description?: string;
      displayOrder?: number;
      isActive?: boolean;
    }
  ): Promise<Brand> {
    const res = await apiClient.put<ApiResponse<Brand>>(`/admin/brands/${id}`, payload);
    return res.data.data;
  },

  async deleteBrand(id: number): Promise<void> {
    await apiClient.delete(`/admin/brands/${id}`);
  },

  // --- CN 09: Products, SKUs & Image Upload ---
  async getProducts(params?: {
    keyword?: string;
    categoryId?: number;
    brandId?: number;
    productType?: string;
  }): Promise<Product[]> {
    const clean: Record<string, string | number> = {};
    if (params?.keyword?.trim()) clean.keyword = params.keyword.trim();
    if (params?.categoryId) clean.categoryId = params.categoryId;
    if (params?.brandId) clean.brandId = params.brandId;
    if (params?.productType && params.productType !== 'ALL') clean.productType = params.productType;

    const res = await apiClient.get<ApiResponse<Product[]>>('/admin/products', { params: clean });
    return res.data.data ?? [];
  },

  async createProduct(payload: any): Promise<Product> {
    const res = await apiClient.post<ApiResponse<Product>>('/admin/products', payload);
    return res.data.data;
  },

  async updateProduct(id: number, payload: any): Promise<Product> {
    const res = await apiClient.put<ApiResponse<Product>>(`/admin/products/${id}`, payload);
    return res.data.data;
  },

  async toggleProductVisibility(id: number, isActive: boolean): Promise<Product> {
    const res = await apiClient.patch<ApiResponse<Product>>(
      `/admin/products/${id}/visibility`,
      { isActive }
    );
    return res.data.data;
  },

  async updateProductImages(
    productId: number,
    images: Array<{
      imageUrl: string;
      altText?: string;
      colorLabel?: string | null;
      skuId?: number | null;
      displayOrder?: number;
      isPrimary?: boolean;
      sourcePageUrl?: string | null;
    }>
  ): Promise<Product> {
    const res = await apiClient.put<ApiResponse<Product>>(
      `/admin/products/${productId}/images`,
      images
    );
    return res.data.data;
  },

  async createSku(productId: number, payload: any): Promise<ProductSku> {
    const res = await apiClient.post<ApiResponse<ProductSku>>(
      `/admin/products/${productId}/skus`,
      payload
    );
    return res.data.data;
  },

  async updateSku(skuId: number, payload: any): Promise<ProductSku> {
    const res = await apiClient.put<ApiResponse<ProductSku>>(`/admin/skus/${skuId}`, payload);
    return res.data.data;
  },

  async toggleSkuVisibility(skuId: number, isActive: boolean): Promise<ProductSku> {
    const res = await apiClient.patch<ApiResponse<ProductSku>>(
      `/admin/skus/${skuId}/visibility`,
      { isActive }
    );
    return res.data.data;
  },

  async uploadImage(file: File): Promise<string> {
    const formData = new FormData();
    formData.append('file', file);
    const res = await apiClient.post<ApiResponse<{ imageUrl: string }>>(
      '/admin/uploads/image',
      formData,
      { headers: { 'Content-Type': 'multipart/form-data' } }
    );
    const rawUrl = res.data.data.imageUrl;
    if (rawUrl.startsWith('/uploads/')) {
      const apiOrigin = (import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080/api/v1')
        .replace(/\/api\/v1\/?$/, '');
      return `${apiOrigin}${rawUrl}`;
    }
    return rawUrl;
  },

  // --- CN 17: Stores ---
  async getStores(keyword?: string): Promise<Store[]> {
    const res = await apiClient.get<ApiResponse<Store[]>>('/admin/stores', {
      params: keyword?.trim() ? { keyword: keyword.trim() } : {},
    });
    return res.data.data ?? [];
  },

  async createStore(payload: any): Promise<Store> {
    const res = await apiClient.post<ApiResponse<Store>>('/admin/stores', payload);
    return res.data.data;
  },

  async updateStore(storeId: number, payload: any): Promise<Store> {
    const res = await apiClient.put<ApiResponse<Store>>(`/admin/stores/${storeId}`, payload);
    return res.data.data;
  },

  async toggleStoreStatus(storeId: number, isActive: boolean): Promise<Store> {
    const res = await apiClient.patch<ApiResponse<Store>>(
      `/admin/stores/${storeId}/status`,
      { isActive }
    );
    return res.data.data;
  },

  // --- CN 18: Staff & Assignments ---
  async getStaffList(params?: {
    storeId?: number;
    role?: string;
    status?: string;
    keyword?: string;
  }): Promise<StaffMember[]> {
    const clean: Record<string, string | number> = {};
    if (params?.storeId) clean.storeId = params.storeId;
    if (params?.role && params.role !== 'ALL') clean.role = params.role;
    if (params?.status && params.status !== 'ALL') clean.status = params.status;
    if (params?.keyword?.trim()) clean.keyword = params.keyword.trim();

    const res = await apiClient.get<ApiResponse<StaffMember[]>>('/admin/staff', {
      params: clean,
    });
    return res.data.data ?? [];
  },

  async createStaff(payload: {
    fullName: string;
    employeeCode: string;
    jobTitle: string;
    role: 'STAFF' | 'ADMIN';
    loginMethod: 'PHONE' | 'GOOGLE';
    phoneNumber?: string;
    email?: string;
    storeId?: number;
    assignmentReason?: string;
  }): Promise<StaffMember> {
    const res = await apiClient.post<ApiResponse<StaffMember>>('/admin/staff', payload);
    return res.data.data;
  },

  async updateStaff(
    staffId: number,
    payload: { fullName: string; employeeCode: string; jobTitle: string }
  ): Promise<StaffMember> {
    const res = await apiClient.put<ApiResponse<StaffMember>>(`/admin/staff/${staffId}`, payload);
    return res.data.data;
  },

  async transferStaffStore(
    staffId: number,
    toStoreId: number,
    reason: string
  ): Promise<StaffMember> {
    const res = await apiClient.patch<ApiResponse<StaffMember>>(
      `/admin/staff/${staffId}/transfer-store`,
      { toStoreId, reason }
    );
    return res.data.data;
  },

  async updateStaffStatus(
    staffId: number,
    status: 'ACTIVE' | 'LOCKED'
  ): Promise<StaffMember> {
    const res = await apiClient.patch<ApiResponse<StaffMember>>(
      `/admin/staff/${staffId}/status`,
      { status }
    );
    return res.data.data;
  },

  async getStaffAssignments(staffUserId?: number): Promise<StaffAssignmentHistory[]> {
    const res = await apiClient.get<ApiResponse<StaffAssignmentHistory[]>>(
      '/admin/staff/assignments',
      { params: staffUserId ? { staffUserId } : {} }
    );
    return res.data.data ?? [];
  },

  // --- CN 22: Device Models & Accessory Compatibility ---
  async getDeviceModels(): Promise<
    Array<{
      id: number;
      brandId: number;
      brandName: string;
      brandSlug?: string;
      productId?: number | null;
      modelName: string;
      slug: string;
      releaseYear?: number;
      isActive: boolean;
    }>
  > {
    const res = await apiClient.get<ApiResponse<any[]>>('/admin/device-models');
    return res.data.data ?? [];
  },

  async createDeviceModel(payload: {
    brandId: number;
    productId?: number | null;
    modelName: string;
    slug?: string;
    releaseYear?: number;
    isActive?: boolean;
  }): Promise<any> {
    const res = await apiClient.post<ApiResponse<any>>('/admin/device-models', payload);
    return res.data.data;
  },

  async getProductCompatibilities(productId: number): Promise<Array<Record<string, any>>> {
    const res = await apiClient.get<ApiResponse<Array<Record<string, any>>>>(
      `/admin/products/${productId}/compatibilities`
    );
    return res.data.data ?? [];
  },

  async updateProductCompatibilities(
    productId: number,
    items: Array<{ skuId?: number | null; deviceModelId: number; compatibilityNote?: string }>
  ): Promise<Array<Record<string, any>>> {
    const res = await apiClient.put<ApiResponse<Array<Record<string, any>>>>(
      `/admin/products/${productId}/compatibilities`,
      items
    );
    return res.data.data ?? [];
  },

  // --- CN 23: Cross-selling Combos ---
  async getCrossSellCombos(productId: number): Promise<any[]> {
    const res = await apiClient.get<ApiResponse<any[]>>(
      `/admin/products/${productId}/cross-sell-combos`
    );
    return res.data.data ?? [];
  },

  async upsertCrossSellCombo(
    productId: number,
    payload: {
      companionSkuId: number;
      discountType: 'PERCENTAGE' | 'FIXED_AMOUNT' | 'COMBO_PRICE';
      discountValue: number;
      maxQuantityPerOrder?: number;
      isActive?: boolean;
    }
  ): Promise<any> {
    const res = await apiClient.post<ApiResponse<any>>(
      `/admin/products/${productId}/cross-sell-combos`,
      payload
    );
    return res.data.data;
  },

  async deleteCrossSellCombo(comboId: number): Promise<void> {
    await apiClient.delete(`/admin/cross-sell-combos/${comboId}`);
  },
};
