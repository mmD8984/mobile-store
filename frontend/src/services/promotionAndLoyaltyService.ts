import { apiClient } from './apiClient';
import { ApiResponse, VatInvoiceRecord } from '@/types/models';

export interface VoucherItem {
  id: number;
  code: string;
  name: string;
  description?: string;
  discountType: 'PERCENTAGE' | 'FIXED_AMOUNT';
  discountValue: number;
  maxDiscountAmount?: number | null;
  minOrderAmount: number;
  totalQuota: number;
  usedCount: number;
  remainingQuota: number;
  usageLimitPerUser: number;
  userRemainingUses?: number;
  startAt: string;
  endAt: string;
  isActive: boolean;
}

export interface VoucherPreviewResult {
  voucherId: number;
  code: string;
  name: string;
  discountType: 'PERCENTAGE' | 'FIXED_AMOUNT';
  discountValue: number;
  maxDiscountAmount?: number | null;
  minOrderAmount: number;
  appliedDiscountAmount: number;
}

export interface FlashSaleItemDto {
  id: number;
  campaignId: number;
  skuId: number;
  skuCode: string;
  skuName: string;
  productId: number;
  productSlug: string;
  productName: string;
  brandName: string;
  thumbnailUrl?: string;
  listPrice: number;
  regularSalePrice: number;
  flashSalePrice: number;
  discountPercent: number;
  quotaQuantity: number;
  soldQuantity: number;
  remainingQuantity: number;
  maxPerCustomer: number;
}

export interface FlashSaleCampaign {
  id: number;
  name: string;
  bannerUrl?: string;
  startAt: string;
  endAt: string;
  serverNow?: string;
  status: string;
  items: FlashSaleItemDto[];
}

export interface LoyaltyTierInfo {
  id: number;
  code: string;
  name: string;
  minAnnualSpend: number;
  earnRatePercent: number;
  tierDiscountPercent: number;
  benefitsDescription?: string;
  displayOrder: number;
  isActive: boolean;
}

export interface LoyaltyPointTx {
  id: number;
  userId: number;
  orderId?: number | null;
  transactionType: string;
  pointsDelta: number;
  pointsBalanceAfter: number;
  otpVerified?: boolean;
  note?: string;
  createdAt: string;
}

export interface LoyaltySummary {
  userId: number;
  accountType: 'PHONE' | 'GOOGLE';
  currentPoints: number;
  pointValueVnd: number;
  otpThresholdPoints: number;
  annualSpend: number;
  lifetimeSpend: number;
  currentTier: LoyaltyTierInfo;
  nextTier?: LoyaltyTierInfo | null;
  amountToNextTier: number;
  allTiers: LoyaltyTierInfo[];
  recentTransactions: LoyaltyPointTx[];
}

export interface SystemConfigItem {
  configKey: string;
  configValue: string;
  dataType: string;
  description?: string;
  updatedAt?: string;
}

export interface UserNotificationItem {
  id: number;
  userId: number;
  notificationType: string;
  title: string;
  body: string;
  referenceType?: string;
  referenceId?: number;
  actionUrl?: string;
  isRead: boolean;
  readAt?: string;
  createdAt: string;
}

export interface TaxCodeLookupResult {
  taxCode: string;
  companyName: string;
  address: string;
  source?: string;
}

const getApiBaseRoot = () =>
  (import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080/api/v1').replace(/\/$/, '');

export const promotionAndLoyaltyService = {
  // --- CN 40: Vouchers & Flash Sales ---
  async getLiveFlashSales(): Promise<FlashSaleCampaign[]> {
    const res = await apiClient.get<ApiResponse<FlashSaleCampaign[]>>('/promotions/flash-sales/live');
    return res.data.data ?? [];
  },

  async getAvailableVouchers(): Promise<VoucherItem[]> {
    const res = await apiClient.get<ApiResponse<VoucherItem[]>>('/promotions/vouchers/available');
    return res.data.data ?? [];
  },

  async previewVoucher(code: string, subtotalAmount: number): Promise<VoucherPreviewResult> {
    const res = await apiClient.post<ApiResponse<VoucherPreviewResult>>(
      '/promotions/vouchers/preview',
      { code: code.trim(), subtotalAmount }
    );
    return res.data.data;
  },

  async getAllVouchersAdmin(): Promise<VoucherItem[]> {
    const res = await apiClient.get<ApiResponse<VoucherItem[]>>('/admin/promotions/vouchers');
    return res.data.data ?? [];
  },

  async createVoucherAdmin(payload: {
    code: string;
    name: string;
    description?: string;
    discountType: 'PERCENTAGE' | 'FIXED_AMOUNT';
    discountValue: number;
    maxDiscountAmount?: number | null;
    minOrderAmount: number;
    totalQuota: number;
    usageLimitPerUser: number;
    startAt: string;
    endAt: string;
    isActive?: boolean;
  }): Promise<VoucherItem> {
    const res = await apiClient.post<ApiResponse<VoucherItem>>('/admin/promotions/vouchers', payload);
    return res.data.data;
  },

  async updateVoucherAdmin(id: number, payload: any): Promise<VoucherItem> {
    const res = await apiClient.put<ApiResponse<VoucherItem>>(
      `/admin/promotions/vouchers/${id}`,
      payload
    );
    return res.data.data;
  },

  async getAllFlashSalesAdmin(): Promise<FlashSaleCampaign[]> {
    const res = await apiClient.get<ApiResponse<FlashSaleCampaign[]>>(
      '/admin/promotions/flash-sales'
    );
    return res.data.data ?? [];
  },

  async createFlashSaleAdmin(payload: {
    name: string;
    bannerUrl?: string;
    startAt: string;
    endAt: string;
    status?: string;
    items: Array<{
      skuId: number;
      flashSalePrice: number;
      quotaQuantity: number;
      maxPerCustomer: number;
    }>;
  }): Promise<FlashSaleCampaign> {
    const res = await apiClient.post<ApiResponse<FlashSaleCampaign>>(
      '/admin/promotions/flash-sales',
      payload
    );
    return res.data.data;
  },

  async updateFlashSaleAdmin(id: number, payload: any): Promise<FlashSaleCampaign> {
    const res = await apiClient.put<ApiResponse<FlashSaleCampaign>>(
      `/admin/promotions/flash-sales/${id}`,
      payload
    );
    return res.data.data;
  },

  // --- CN 43: Loyalty & System Configs ---
  async getMyLoyalty(): Promise<LoyaltySummary> {
    const res = await apiClient.get<ApiResponse<LoyaltySummary>>('/loyalty/me');
    return res.data.data;
  },

  async sendCustomerRedeemOtp(pointsToRedeem: number): Promise<{
    channel: string;
    maskedDestination: string;
    expiresInSeconds: number;
    devOtpCode?: string;
  }> {
    const res = await apiClient.post<ApiResponse<any>>('/loyalty/send-redeem-otp', {
      pointsToRedeem,
    });
    return res.data.data;
  },

  async sendPosCustomerRedeemOtp(
    targetCustomerId: number,
    pointsToRedeem: number
  ): Promise<{
    channel: string;
    maskedDestination: string;
    expiresInSeconds: number;
    devOtpCode?: string;
  }> {
    const res = await apiClient.post<ApiResponse<any>>('/pos/loyalty/send-redeem-otp', {
      targetCustomerId,
      pointsToRedeem,
    });
    return res.data.data;
  },

  async getAllTiersAdmin(): Promise<LoyaltyTierInfo[]> {
    const res = await apiClient.get<ApiResponse<LoyaltyTierInfo[]>>('/admin/loyalty/tiers');
    return res.data.data ?? [];
  },

  async updateTierAdmin(
    id: number,
    payload: {
      name: string;
      minAnnualSpend: number;
      earnRatePercent: number;
      tierDiscountPercent: number;
      benefitsDescription?: string;
      isActive?: boolean;
    }
  ): Promise<LoyaltyTierInfo> {
    const res = await apiClient.put<ApiResponse<LoyaltyTierInfo>>(
      `/admin/loyalty/tiers/${id}`,
      payload
    );
    return res.data.data;
  },

  async getSystemConfigs(): Promise<SystemConfigItem[]> {
    const res = await apiClient.get<ApiResponse<SystemConfigItem[]>>('/admin/system-configs');
    return res.data.data ?? [];
  },

  async updateSystemConfig(configKey: string, configValue: string): Promise<SystemConfigItem> {
    const res = await apiClient.put<ApiResponse<SystemConfigItem>>(
      `/admin/system-configs/${encodeURIComponent(configKey)}`,
      { configValue }
    );
    return res.data.data;
  },

  // --- CN 42: VAT E-Invoice ---
  async lookupTaxCode(taxCode: string): Promise<TaxCodeLookupResult> {
    const res = await apiClient.get<ApiResponse<TaxCodeLookupResult>>(
      `/vat/lookup-tax-code/${encodeURIComponent(taxCode.trim())}`
    );
    return res.data.data;
  },

  async getInvoiceByOrder(orderId: number): Promise<VatInvoiceRecord | null> {
    const res = await apiClient.get<ApiResponse<VatInvoiceRecord | null>>(
      `/vat/orders/${orderId}`
    );
    return res.data.data ?? null;
  },

  async getAllInvoicesAdmin(): Promise<VatInvoiceRecord[]> {
    const res = await apiClient.get<ApiResponse<VatInvoiceRecord[]>>('/admin/vat-invoices');
    return res.data.data ?? [];
  },

  async issueInvoiceAdmin(
    orderId: number,
    optionalInput?: {
      buyerTaxCode: string;
      buyerCompanyName: string;
      buyerAddress: string;
      receiverEmail: string;
    }
  ): Promise<VatInvoiceRecord> {
    const res = await apiClient.post<ApiResponse<VatInvoiceRecord>>(
      `/admin/vat-invoices/orders/${orderId}/issue`,
      optionalInput ?? null
    );
    return res.data.data;
  },

  getInvoicePdfUrl(invoiceId: number): string {
    return `${getApiBaseRoot()}/vat/invoices/${invoiceId}/pdf`;
  },

  getInvoiceXmlUrl(invoiceId: number): string {
    return `${getApiBaseRoot()}/vat/invoices/${invoiceId}/xml`;
  },

  // --- CN 25 & CN 29: User Notifications & PWA Push ---
  async getMyNotifications(): Promise<{ unreadCount: number; items: UserNotificationItem[] }> {
    const res = await apiClient.get<ApiResponse<{ unreadCount: number; items: UserNotificationItem[] }>>(
      '/notifications'
    );
    return res.data.data ?? { unreadCount: 0, items: [] };
  },

  async markNotificationRead(id: number): Promise<void> {
    await apiClient.patch(`/notifications/${id}/read`);
  },

  async markAllNotificationsRead(): Promise<void> {
    await apiClient.patch('/notifications/read-all');
  },

  async registerPushSubscription(payload: {
    endpoint: string;
    p256dhKey: string;
    authKey: string;
    userAgent?: string;
  }): Promise<void> {
    await apiClient.post('/notifications/push-subscriptions', payload);
  },
};
