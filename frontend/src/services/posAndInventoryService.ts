import { apiClient } from './apiClient';
import { ApiResponse, Order, StoreInventory } from '@/types/models';

export interface PosCatalogSku {
  skuId: number;
  productId: number;
  productName: string;
  brandName: string;
  productType: string;
  requiresSerial: boolean;
  warrantyMonths: number;
  skuCode: string;
  barcode?: string;
  skuName: string;
  listPrice: number;
  salePrice: number;
  thumbnailUrl: string;
  physicalQuantity: number;
  reservedQuantity: number;
  availableQuantity: number;
  availableSampleImeis: string[];
}

export interface PosCustomerLookup {
  userId: number;
  fullName: string;
  accountType: 'PHONE' | 'GOOGLE';
  phoneNumber?: string;
  email?: string;
  loyaltyPoints: number;
  loyaltyTierCode?: string;
  loyaltyTierName?: string;
  tierDiscountPercent?: number;
  otpThresholdPoints?: number;
}

export interface InventoryTransactionRecord {
  id: number;
  storeId: number;
  storeCode: string;
  storeName: string;
  skuId: number;
  skuCode: string;
  productName: string;
  skuName: string;
  transactionType: string;
  quantityChange: number;
  reservedChange: number;
  quantityAfter: number;
  reservedAfter: number;
  availableAfter: number;
  referenceType: string;
  referenceId: number;
  performedByName: string;
  note?: string;
  createdAt: string;
}

export interface SupplierItem {
  id: number;
  code: string;
  name: string;
  taxCode?: string;
  contactPerson?: string;
  phone?: string;
  email?: string;
  address?: string;
  isActive: boolean;
}

export interface ExcelImeiParseResult {
  totalRowsRead: number;
  validImeis: string[];
  invalidEntries: Array<{ imei: string; reason: string }>;
  validImeisBySkuCode: Record<string, string[]>;
}

export interface GoodsReceiptItemRecord {
  id: number;
  skuId: number;
  skuCode: string;
  productName: string;
  skuName: string;
  requiresSerial: boolean;
  quantity: number;
  unitCost: number;
  totalCost: number;
  importedImeis: string[];
}

export interface GoodsReceiptRecord {
  id: number;
  receiptCode: string;
  supplierId: number;
  supplierCode: string;
  supplierName: string;
  storeId: number;
  storeCode: string;
  storeName: string;
  storeAddress: string;
  createdByUserId: number;
  createdByName: string;
  status: string;
  totalQuantity: number;
  totalCostAmount: number;
  note?: string;
  completedAt?: string;
  createdAt: string;
  items: GoodsReceiptItemRecord[];
}

export const posAndInventoryService = {
  // --- CN 19: Mobile POS ---
  async getPosCatalog(storeId?: number, keyword?: string): Promise<PosCatalogSku[]> {
    const params: Record<string, string | number> = {};
    if (storeId !== undefined) params.storeId = storeId;
    if (keyword?.trim()) params.keyword = keyword.trim();
    const res = await apiClient.get<ApiResponse<PosCatalogSku[]>>('/pos/catalog', { params });
    return res.data.data ?? [];
  },

  async lookupCustomer(identifier: string): Promise<PosCustomerLookup | null> {
    const res = await apiClient.get<ApiResponse<PosCustomerLookup | null>>('/pos/customer-lookup', {
      params: { identifier: identifier.trim() },
    });
    return res.data.data ?? null;
  },

  async validatePosImei(params: {
    storeId?: number;
    skuId?: number;
    imei: string;
  }): Promise<{ valid: boolean; serialNumber: string; skuId: number; skuCode: string; skuName: string }> {
    const res = await apiClient.get<ApiResponse<any>>('/pos/validate-imei', { params });
    return res.data.data;
  },

  async createPosOrder(payload: {
    storeId?: number;
    customerIdentifier?: string;
    customerName: string;
    customerPhone: string;
    customerEmail?: string;
    paymentMethod: 'CASH' | 'VIETQR';
    voucherCode?: string;
    loyaltyPointsToRedeem?: number;
    loyaltyOtpCode?: string;
    requiresVatInvoice?: boolean;
    vatInvoiceInfo?: {
      buyerTaxCode: string;
      buyerCompanyName: string;
      buyerAddress: string;
      receiverEmail: string;
    };
    note?: string;
    items: Array<{ skuId: number; quantity: number; imeis?: string[] }>;
  }): Promise<Order> {
    const res = await apiClient.post<ApiResponse<Order>>('/pos/orders', payload);
    return res.data.data;
  },

  async getPosOrderDetail(orderId: number): Promise<Order> {
    const res = await apiClient.get<ApiResponse<Order>>(`/pos/orders/${orderId}`);
    return res.data.data;
  },

  async cancelPendingPosOrder(orderId: number, reason?: string): Promise<Order> {
    const res = await apiClient.post<ApiResponse<Order>>(
      `/pos/orders/${orderId}/cancel`,
      reason ? { reason } : {}
    );
    return res.data.data;
  },

  // --- CN 20: 2-Layer Store Inventory & Ledger ---
  async getStocks(params?: {
    storeId?: number;
    categorySlug?: string;
    productType?: string;
    stockStatus?: string;
    keyword?: string;
  }): Promise<StoreInventory[]> {
    const clean: Record<string, string | number> = {};
    if (params?.storeId !== undefined) clean.storeId = params.storeId;
    if (params?.categorySlug && params.categorySlug !== 'ALL') clean.categorySlug = params.categorySlug;
    if (params?.productType && params.productType !== 'ALL') clean.productType = params.productType;
    if (params?.stockStatus && params.stockStatus !== 'ALL') clean.stockStatus = params.stockStatus;
    if (params?.keyword?.trim()) clean.keyword = params.keyword.trim();

    const res = await apiClient.get<ApiResponse<StoreInventory[]>>('/inventory/stocks', {
      params: clean,
    });
    return res.data.data ?? [];
  },

  async getInStockSerials(skuId: number, storeId?: number): Promise<string[]> {
    const params: Record<string, number> = { skuId };
    if (storeId !== undefined) params.storeId = storeId;
    const res = await apiClient.get<ApiResponse<string[]>>('/inventory/serials', { params });
    return res.data.data ?? [];
  },

  async getTransactions(params?: {
    storeId?: number;
    skuId?: number;
    transactionType?: string;
  }): Promise<InventoryTransactionRecord[]> {
    const clean: Record<string, string | number> = {};
    if (params?.storeId !== undefined) clean.storeId = params.storeId;
    if (params?.skuId !== undefined) clean.skuId = params.skuId;
    if (params?.transactionType && params.transactionType !== 'ALL') {
      clean.transactionType = params.transactionType;
    }
    const res = await apiClient.get<ApiResponse<InventoryTransactionRecord[]>>(
      '/inventory/transactions',
      { params: clean }
    );
    return res.data.data ?? [];
  },

  async adjustStocktake(payload: {
    storeId?: number;
    skuId: number;
    newQuantity: number;
    reason: string;
    addedImeis?: string[];
    removedImeis?: string[];
  }): Promise<StoreInventory> {
    const res = await apiClient.post<ApiResponse<StoreInventory>>(
      '/inventory/stocktake-adjust',
      payload
    );
    return res.data.data;
  },

  // --- CN 37: Suppliers & Goods Receipts (Barcode + Excel) ---
  async getSuppliers(): Promise<SupplierItem[]> {
    const res = await apiClient.get<ApiResponse<SupplierItem[]>>('/suppliers');
    return res.data.data ?? [];
  },

  async createSupplier(payload: {
    code: string;
    name: string;
    taxCode?: string;
    contactPerson?: string;
    phone?: string;
    email?: string;
    address?: string;
  }): Promise<SupplierItem> {
    const res = await apiClient.post<ApiResponse<SupplierItem>>('/suppliers', payload);
    return res.data.data;
  },

  async downloadImeiExcelTemplate(): Promise<void> {
    const res = await apiClient.get('/goods-receipts/imei-template', {
      responseType: 'blob',
    });
    const url = window.URL.createObjectURL(new Blob([res.data]));
    const link = document.createElement('a');
    link.href = url;
    link.setAttribute('download', 'Mau_Nhap_Kho_Lo_IMEI_15_So.xlsx');
    document.body.appendChild(link);
    link.click();
    link.remove();
    window.URL.revokeObjectURL(url);
  },

  async parseImeiExcel(file: File): Promise<ExcelImeiParseResult> {
    const formData = new FormData();
    formData.append('file', file);
    const res = await apiClient.post<ApiResponse<ExcelImeiParseResult>>(
      '/goods-receipts/parse-imei-excel',
      formData,
      {
        headers: { 'Content-Type': 'multipart/form-data' },
      }
    );
    return res.data.data;
  },

  async createGoodsReceipt(payload: {
    storeId?: number;
    supplierId: number;
    note?: string;
    items: Array<{
      skuId: number;
      quantity: number;
      unitCost: number;
      imeis?: string[];
    }>;
  }): Promise<GoodsReceiptRecord> {
    const res = await apiClient.post<ApiResponse<GoodsReceiptRecord>>('/goods-receipts', payload);
    return res.data.data;
  },

  async getGoodsReceipts(storeId?: number): Promise<GoodsReceiptRecord[]> {
    const res = await apiClient.get<ApiResponse<GoodsReceiptRecord[]>>('/goods-receipts', {
      params: storeId !== undefined ? { storeId } : {},
    });
    return res.data.data ?? [];
  },

  async getGoodsReceiptDetail(receiptId: number): Promise<GoodsReceiptRecord> {
    const res = await apiClient.get<ApiResponse<GoodsReceiptRecord>>(
      `/goods-receipts/${receiptId}`
    );
    return res.data.data;
  },
};
