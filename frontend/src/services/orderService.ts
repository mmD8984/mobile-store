import { apiClient } from './apiClient';
import {
  ApiResponse,
  FulfillmentEvaluation,
  Order,
} from '@/types/models';
import { OrderChannel, OrderStatus, PaymentMethod } from '@/types/enums';

export interface EvaluateFulfillmentPayload {
  addressId?: number;
  latitude?: number;
  longitude?: number;
  carrierCode?: string;
  items?: Array<{ skuId: number; quantity: number; crossSellComboId?: number | null }>;
}

export interface VatInvoiceInputPayload {
  buyerTaxCode: string;
  buyerCompanyName: string;
  buyerAddress: string;
  receiverEmail: string;
}

export interface PlaceDeliveryOrderPayload {
  orderChannel?: OrderChannel;
  addressId?: number;
  preferredStoreId?: number;
  pickupStoreId?: number;
  expectedPickupAt?: string;
  allowSplitOrder?: boolean;
  carrierCode?: 'GHN' | 'GHTK';
  recipientName?: string;
  recipientPhone?: string;
  province?: string;
  district?: string;
  ward?: string;
  streetAddress?: string;
  latitude?: number;
  longitude?: number;
  saveToAddressBook?: boolean;
  paymentMethod: PaymentMethod;
  applyFlashSale?: boolean;
  voucherCode?: string;
  loyaltyPointsToRedeem?: number;
  loyaltyOtpCode?: string;
  requiresVatInvoice?: boolean;
  vatInvoiceInfo?: VatInvoiceInputPayload;
  note?: string;
  items?: Array<{ skuId: number; quantity: number; crossSellComboId?: number | null }>;
}

export const orderService = {
  async evaluateFulfillment(payload: EvaluateFulfillmentPayload): Promise<FulfillmentEvaluation> {
    const res = await apiClient.post<ApiResponse<FulfillmentEvaluation>>(
      '/orders/evaluate-fulfillment',
      payload
    );
    return res.data.data;
  },

  async placeDeliveryOrder(payload: PlaceDeliveryOrderPayload): Promise<Order> {
    const res = await apiClient.post<ApiResponse<Order>>('/orders/checkout', payload);
    return res.data.data;
  },

  async getMyOrders(status?: string, keyword?: string): Promise<Order[]> {
    const params: Record<string, string> = {};
    if (status && status !== 'ALL') params.status = status;
    if (keyword?.trim()) params.keyword = keyword.trim();
    const res = await apiClient.get<ApiResponse<Order[]>>('/orders/my-orders', { params });
    return res.data.data ?? [];
  },

  async getMyOrderDetail(idOrCode: string | number): Promise<Order> {
    const res = await apiClient.get<ApiResponse<Order>>(
      `/orders/my-orders/${encodeURIComponent(String(idOrCode))}`
    );
    return res.data.data;
  },

  async cancelMyOrder(orderId: number, cancelReason: string): Promise<Order> {
    const res = await apiClient.post<ApiResponse<Order>>(
      `/orders/my-orders/${orderId}/cancel`,
      { cancelReason }
    );
    return res.data.data;
  },

  async getManagedOrders(params?: {
    storeId?: number;
    orderChannel?: string;
    orderStatus?: string;
    paymentStatus?: string;
    keyword?: string;
  }): Promise<Order[]> {
    const clean: Record<string, string | number> = {};
    if (params?.storeId !== undefined) clean.storeId = params.storeId;
    if (params?.orderChannel && params.orderChannel !== 'ALL') clean.orderChannel = params.orderChannel;
    if (params?.orderStatus && params.orderStatus !== 'ALL') clean.orderStatus = params.orderStatus;
    if (params?.paymentStatus && params.paymentStatus !== 'ALL') clean.paymentStatus = params.paymentStatus;
    if (params?.keyword?.trim()) clean.keyword = params.keyword.trim();

    const res = await apiClient.get<ApiResponse<Order[]>>('/orders/manage', { params: clean });
    return res.data.data ?? [];
  },

  async getManagedOrderDetail(orderId: number): Promise<Order> {
    const res = await apiClient.get<ApiResponse<Order>>(`/orders/manage/${orderId}`);
    return res.data.data;
  },

  async scanAssignSerial(orderId: number, orderItemId: number, serialNumber: string): Promise<Order> {
    const res = await apiClient.post<ApiResponse<Order>>(
      `/orders/manage/${orderId}/items/${orderItemId}/serials`,
      { serialNumber: serialNumber.trim() }
    );
    return res.data.data;
  },

  async removeAssignedSerial(
    orderId: number,
    orderItemId: number,
    serialNumber: string
  ): Promise<Order> {
    const res = await apiClient.delete<ApiResponse<Order>>(
      `/orders/manage/${orderId}/items/${orderItemId}/serials/${encodeURIComponent(serialNumber)}`
    );
    return res.data.data;
  },

  async updateManagedOrderStatus(
    orderId: number,
    nextStatus: OrderStatus,
    note?: string
  ): Promise<Order> {
    const res = await apiClient.patch<ApiResponse<Order>>(
      `/orders/manage/${orderId}/status`,
      { nextStatus, note }
    );
    return res.data.data;
  },

  async pushOrderTo3pl(
    orderId: number,
    carrierCode: 'GHN' | 'GHTK',
    markOrderShipping = true
  ): Promise<Order> {
    const res = await apiClient.post<ApiResponse<Order>>(
      `/orders/manage/${orderId}/push-3pl`,
      { carrierCode, markOrderShipping }
    );
    return res.data.data;
  },

  async confirmReturnRestock(
    orderId: number,
    scannedImeis: string[],
    note: string
  ): Promise<Order> {
    const res = await apiClient.post<ApiResponse<Order>>(
      `/orders/manage/${orderId}/confirm-return-restock`,
      { scannedImeis, note }
    );
    return res.data.data;
  },

  async confirmBankTransferPayment(
    orderId: number,
    gatewayTransactionId?: string,
    note?: string
  ): Promise<Order> {
    const res = await apiClient.patch<ApiResponse<Order>>(
      `/admin/orders/${orderId}/confirm-payment`,
      { gatewayTransactionId, note }
    );
    return res.data.data;
  },

  async confirmInStoreCashPayment(
    orderId: number,
    note?: string
  ): Promise<{ alreadyPaid: boolean; infoMessage: string; order: Order }> {
    const res = await apiClient.post<
      ApiResponse<{ alreadyPaid: boolean; infoMessage: string; order: Order }>
    >(`/orders/manage/${orderId}/confirm-cash-payment`, note?.trim() ? { note: note.trim() } : {});
    return res.data.data;
  },

  async processOrderRefund(
    orderId: number,
    payload: {
      refundType: 'REFUNDED' | 'PARTIALLY_REFUNDED';
      refundAmount?: number;
      bankReferenceCode?: string;
      note: string;
    }
  ): Promise<Order> {
    const res = await apiClient.post<ApiResponse<Order>>(
      `/admin/orders/${orderId}/process-refund`,
      payload
    );
    return res.data.data;
  },
};
