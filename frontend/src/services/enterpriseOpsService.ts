import { apiClient } from './apiClient';
import { ApiResponse, Order } from '@/types/models';
import { LoyaltyPointTx } from './promotionAndLoyaltyService';

// --- CN 38: Stock Transfers ---
export interface TransferSerialRecord {
  id: number;
  serialId: number;
  serialNumber: string;
  scannedOutAt?: string;
  scannedInAt?: string;
  isReceivedVerified: boolean;
}

export interface TransferItemRecord {
  id: number;
  skuId: number;
  skuCode: string;
  productName: string;
  skuName: string;
  requiresSerial: boolean;
  requestedQuantity: number;
  shippedQuantity: number;
  receivedQuantity: number;
  serials: TransferSerialRecord[];
}

export interface StockTransferRecord {
  id: number;
  transferCode: string;
  fromStoreId: number;
  fromStoreCode: string;
  fromStoreName: string;
  fromStoreAddress: string;
  toStoreId: number;
  toStoreCode: string;
  toStoreName: string;
  toStoreAddress: string;
  status: 'PENDING' | 'TRANSFER_HOLD' | 'IN_TRANSIT' | 'COMPLETED' | 'CANCELLED';
  note?: string;
  approvedAt?: string;
  shippedAt?: string;
  receivedAt?: string;
  createdAt: string;
  items: TransferItemRecord[];
}

// --- CN 39: 30-Day 1-to-1 IMEI RMA ---
export interface ImeiRmaLookupResult {
  eligible: boolean;
  ineligibilityReason?: string;
  daysSinceSold: number;
  maxWindowDays: number;
  orderId: number;
  orderCode: string;
  orderChannel: string;
  orderItemId: number;
  orderItemQuantity: number;
  activeSoldSerialCount: number;
  estimatedSingleUnitRefundAmount: number;
  serialId: number;
  serialNumber: string;
  serialStatus: string;
  skuId: number;
  skuCode: string;
  productName: string;
  skuName: string;
  unitPrice: number;
  customerName: string;
  customerPhone: string;
  soldAt?: string;
  warrantyExpiresAt?: string;
  availableReplacementImeisAtStore: string[];
}

export interface RmaRecord {
  id: number;
  rmaCode: string;
  orderId: number;
  orderCode: string;
  orderPaymentStatus: string;
  orderItemId: number;
  storeId: number;
  storeName: string;
  rmaType: 'EXCHANGE_SAME_SKU' | 'EXCHANGE_OTHER_SKU' | 'RETURN_REFUND';
  returnedProductName: string;
  returnedSkuCode: string;
  returnedSkuName: string;
  returnedImei: string;
  replacementProductName?: string;
  replacementSkuCode?: string;
  replacementSkuName?: string;
  replacementImei?: string;
  defectReason: string;
  technicalAssessment?: string;
  priceDifferenceAmount: number;
  refundAmount: number;
  status: string;
  completedAt?: string;
  createdAt: string;
}

// --- CN 35: Customer 360 ---
export interface Customer360Summary {
  userId: number;
  fullName: string;
  accountType: 'PHONE' | 'GOOGLE';
  phoneNumber?: string;
  email?: string;
  status: 'ACTIVE' | 'LOCKED' | 'INACTIVE';
  loyaltyTierCode?: string;
  loyaltyTierName?: string;
  loyaltyPoints: number;
  lifetimeSpend: number;
  annualSpend: number;
  completedOrdersCount: number;
  cancelledOrdersCount: number;
  cancelRatePercent: number;
  ownedDevicesCount: number;
  customerTags?: string;
  internalCareNotes?: string;
  memberSince: string;
}

export interface CustomerOwnedDevice {
  serialId: number;
  serialNumber: string;
  skuCode: string;
  productName: string;
  skuName: string;
  soldStoreName: string;
  lifecycleStatus: string;
  warrantyStatus: string;
  remainingWarrantyDays: number;
  replacedByImei?: string;
  soldAt?: string;
  warrantyExpiresAt?: string;
}

export interface Customer360Detail {
  profile: Customer360Summary;
  orders: Order[];
  devices: CustomerOwnedDevice[];
  loyaltyHistory: LoyaltyPointTx[];
}

// --- CN 36: Dashboard KPI & O2O Attribution ---
export interface DashboardKpiReport {
  fromDate: string;
  toDate: string;
  realizedNetRevenue: number;
  grossRevenue: number;
  totalRefundedAmount: number;
  averageOrderValue: number;
  totalOrdersCount: number;
  completedOrdersCount: number;
  processingOrdersCount: number;
  cancelledOrdersCount: number;
  completionRatePercent: number;
  cancelRatePercent: number;
  channelBreakdown: Array<{
    orderChannel: string;
    channelLabel: string;
    ordersCount: number;
    realizedRevenue: number;
    revenueSharePercent: number;
  }>;
  dailySeries: Array<{
    reportDate: string;
    completedOrdersCount: number;
    realizedRevenue: number;
  }>;
  branchAttributions: Array<{
    storeId: number;
    storeCode: string;
    storeName: string;
    completedOrdersCount: number;
    deliveryRevenue: number;
    clickCollectRevenue: number;
    posRevenue: number;
    grossRevenue: number;
    refundedAmount: number;
    realizedRevenue: number;
  }>;
  topSellingSkus: Array<{
    skuId: number;
    skuCode: string;
    productName: string;
    skuName: string;
    unitsSold: number;
    revenue: number;
  }>;
  lowStockAlerts: Array<{
    storeId: number;
    storeName: string;
    skuId: number;
    skuCode: string;
    productName: string;
    skuName: string;
    physicalQuantity: number;
    reservedQuantity: number;
    availableQuantity: number;
    lowStockThreshold: number;
  }>;
}

// --- CN 41: 3PL Shipping ---
export interface CarrierQuote {
  carrierCode: 'GHN' | 'GHTK';
  carrierName: string;
  shippingFee: number;
  estimatedDeliveryText: string;
}

const getApiBaseRoot = () =>
  (import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080/api/v1').replace(/\/$/, '');

export const enterpriseOpsService = {
  // --- CN 38: Stock Transfers ---
  async listTransfers(params?: {
    storeId?: number;
    status?: string;
  }): Promise<StockTransferRecord[]> {
    const clean: Record<string, string | number> = {};
    if (params?.storeId) clean.storeId = params.storeId;
    if (params?.status && params.status !== 'ALL') clean.status = params.status;
    const res = await apiClient.get<ApiResponse<StockTransferRecord[]>>('/transfers', {
      params: clean,
    });
    return res.data.data ?? [];
  },

  async getTransferDetail(id: number): Promise<StockTransferRecord> {
    const res = await apiClient.get<ApiResponse<StockTransferRecord>>(`/transfers/${id}`);
    return res.data.data;
  },

  async createTransfer(payload: {
    fromStoreId: number;
    toStoreId: number;
    items: Array<{ skuId: number; quantity: number }>;
    note?: string;
  }): Promise<StockTransferRecord> {
    const res = await apiClient.post<ApiResponse<StockTransferRecord>>('/transfers', payload);
    return res.data.data;
  },

  async holdTransferStock(id: number): Promise<StockTransferRecord> {
    const res = await apiClient.post<ApiResponse<StockTransferRecord>>(`/transfers/${id}/hold`);
    return res.data.data;
  },

  async scanOutTransferSerial(
    transferId: number,
    itemId: number,
    serialNumber: string
  ): Promise<StockTransferRecord> {
    const res = await apiClient.post<ApiResponse<StockTransferRecord>>(
      `/transfers/${transferId}/items/${itemId}/scan-out`,
      { serialNumber: serialNumber.trim() }
    );
    return res.data.data;
  },

  async dispatchTransfer(id: number): Promise<StockTransferRecord> {
    const res = await apiClient.post<ApiResponse<StockTransferRecord>>(`/transfers/${id}/dispatch`);
    return res.data.data;
  },

  async receiveTransfer(
    id: number,
    payload: { scannedImeis?: string[]; note?: string }
  ): Promise<StockTransferRecord> {
    const res = await apiClient.post<ApiResponse<StockTransferRecord>>(
      `/transfers/${id}/receive`,
      payload
    );
    return res.data.data;
  },

  async cancelTransfer(id: number, reason: string): Promise<StockTransferRecord> {
    const res = await apiClient.post<ApiResponse<StockTransferRecord>>(
      `/transfers/${id}/cancel`,
      { reason }
    );
    return res.data.data;
  },

  getTransferPrintUrl(id: number): string {
    return `${getApiBaseRoot()}/transfers/${id}/print`;
  },

  // --- CN 39: RMA ---
  async lookupRmaImei(imei: string, storeId?: number): Promise<ImeiRmaLookupResult> {
    const res = await apiClient.get<ApiResponse<ImeiRmaLookupResult>>(
      `/rma/lookup-imei/${encodeURIComponent(imei.trim())}`,
      { params: storeId ? { storeId } : {} }
    );
    return res.data.data;
  },

  async listRmaRequests(storeId?: number): Promise<RmaRecord[]> {
    const res = await apiClient.get<ApiResponse<RmaRecord[]>>('/rma', {
      params: storeId ? { storeId } : {},
    });
    return res.data.data ?? [];
  },

  async createRma(payload: {
    storeId?: number;
    defectiveImei: string;
    rmaType: 'EXCHANGE_SAME_SKU' | 'EXCHANGE_OTHER_SKU' | 'RETURN_REFUND';
    defectReason: string;
    technicalAssessment?: string;
    replacementImei?: string;
  }): Promise<RmaRecord> {
    const res = await apiClient.post<ApiResponse<RmaRecord>>('/rma', payload);
    return res.data.data;
  },

  getRmaPrintUrl(id: number): string {
    return `${getApiBaseRoot()}/rma/${id}/print`;
  },

  // --- CN 35: Customer 360 ---
  async listCustomers360(params?: {
    keyword?: string;
    tierCode?: string;
    status?: string;
  }): Promise<Customer360Summary[]> {
    const clean: Record<string, string> = {};
    if (params?.keyword?.trim()) clean.keyword = params.keyword.trim();
    if (params?.tierCode && params.tierCode !== 'ALL') clean.tierCode = params.tierCode;
    if (params?.status && params.status !== 'ALL') clean.status = params.status;
    const res = await apiClient.get<ApiResponse<Customer360Summary[]>>('/admin/customers', {
      params: clean,
    });
    return res.data.data ?? [];
  },

  async getCustomer360Detail(customerId: number): Promise<Customer360Detail> {
    const res = await apiClient.get<ApiResponse<Customer360Detail>>(
      `/admin/customers/${customerId}`
    );
    return res.data.data;
  },

  async updateCustomerCareNotes(
    customerId: number,
    payload: { customerTags?: string; internalCareNotes?: string }
  ): Promise<Customer360Detail> {
    const res = await apiClient.patch<ApiResponse<Customer360Detail>>(
      `/admin/customers/${customerId}/care-notes`,
      payload
    );
    return res.data.data;
  },

  async updateCustomerStatus(
    customerId: number,
    status: 'ACTIVE' | 'LOCKED',
    reason?: string
  ): Promise<Customer360Detail> {
    const res = await apiClient.patch<ApiResponse<Customer360Detail>>(
      `/admin/customers/${customerId}/status`,
      { status, reason }
    );
    return res.data.data;
  },

  // --- CN 36: Dashboard KPI & Excel ---
  async getDashboardKpi(params?: {
    startDate?: string;
    endDate?: string;
    storeId?: number;
    categoryId?: number;
    orderChannel?: string;
  }): Promise<DashboardKpiReport> {
    const clean: Record<string, string | number> = {};
    if (params?.startDate) clean.startDate = params.startDate;
    if (params?.endDate) clean.endDate = params.endDate;
    if (params?.storeId) clean.storeId = params.storeId;
    if (params?.categoryId) clean.categoryId = params.categoryId;
    if (params?.orderChannel && params.orderChannel !== 'ALL') {
      clean.orderChannel = params.orderChannel;
    }
    const res = await apiClient.get<ApiResponse<DashboardKpiReport>>('/admin/dashboard/kpi', {
      params: clean,
    });
    return res.data.data;
  },

  async downloadDashboardExcel(params?: {
    startDate?: string;
    endDate?: string;
    storeId?: number;
    categoryId?: number;
    orderChannel?: string;
  }): Promise<void> {
    const clean: Record<string, string | number> = {};
    if (params?.startDate) clean.startDate = params.startDate;
    if (params?.endDate) clean.endDate = params.endDate;
    if (params?.storeId) clean.storeId = params.storeId;
    if (params?.categoryId) clean.categoryId = params.categoryId;
    if (params?.orderChannel && params.orderChannel !== 'ALL') {
      clean.orderChannel = params.orderChannel;
    }
    const res = await apiClient.get('/admin/dashboard/export-excel', {
      params: clean,
      responseType: 'blob',
    });
    const url = window.URL.createObjectURL(new Blob([res.data]));
    const link = document.createElement('a');
    link.href = url;
    link.setAttribute(
      'download',
      `Bao_Cao_Doanh_Thu_O2O_${new Date().toISOString().slice(0, 10)}.xlsx`
    );
    document.body.appendChild(link);
    link.click();
    link.remove();
    window.URL.revokeObjectURL(url);
  },

  // --- CN 41: 3PL Shipping ---
  async calculateShippingQuotes(payload: {
    distanceKm?: number;
    totalWeightGrams?: number;
    subtotalAmount?: number;
  }): Promise<CarrierQuote[]> {
    const res = await apiClient.post<ApiResponse<CarrierQuote[]>>(
      '/shipping/calculate-fee',
      payload
    );
    return res.data.data ?? [];
  },

  getShipmentLabelUrl(shipmentId: number): string {
    return `${getApiBaseRoot()}/shipments/${shipmentId}/label`;
  },
};
