import {
  OrderChannel,
  OrderStatus,
  PaymentMethod,
  PaymentStatus,
  ProductType,
  RoleType,
  UserStatus,
} from './enums';

export interface Store {
  id: number;
  code: string;
  name: string;
  address: string;
  province: string;
  district: string;
  ward?: string;
  hotline: string;
  email?: string;
  openTime: string;
  closeTime: string;
  latitude: number;
  longitude: number;
  imageUrl?: string;
  isMainStore: boolean;
  canFulfillOnline: boolean;
  canClickAndCollect: boolean;
  isActive: boolean;
  activeOrdersCount?: number;
}

export interface StoreAvailabilityWithDistance extends Store {
  distanceKm: number;
  skuId?: number;
  physicalQuantity: number;
  reservedQuantity: number;
  availableQuantity: number;
  isInStockForRequestedQty: boolean;
}

export interface ApiResponse<T = any> {
  status: number;
  code?: string;
  message?: string;
  fieldErrors?: Record<string, string>;
  data: T;
  timestamp?: string;
}

export interface AuthResponse {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
  user: User;
}

export interface User {
  id: number;
  fullName: string;
  role: RoleType;
  accountType?: 'PHONE' | 'GOOGLE';
  phoneNumber?: string | null;
  isPhoneVerified?: boolean;
  email?: string | null;
  isEmailVerified?: boolean;
  dateOfBirth?: string | null;
  googleSub?: string;
  employeeCode?: string;
  jobTitle?: string;
  storeId?: number;
  storeName?: string;
  status?: UserStatus;
  avatarUrl?: string | null;
  loyaltyTierId?: number;
  loyaltyPoints: number;
  username?: string;
  roleBadge?: string;
  department?: string;
}

export interface UserAddress {
  id: number;
  userId: number;
  label: string;
  recipientName: string;
  recipientPhone: string;
  province: string;
  district: string;
  ward: string;
  streetAddress: string;
  fullAddress?: string;
  latitude?: number;
  longitude?: number;
  isDefault: boolean;
  createdAt?: string;
}

export interface SpecFilterTemplateField {
  key: string;
  label: string;
  values: Array<string | number | boolean>;
}

export interface Category {
  id: number;
  parentId?: number | null;
  parentName?: string | null;
  name: string;
  slug: string;
  description?: string;
  iconUrl?: string;
  specFilterTemplate?: SpecFilterTemplateField[];
  displayOrder?: number;
  isActive: boolean;
  productCount?: number;
}

export interface Brand {
  id: number;
  name: string;
  slug: string;
  logoUrl?: string;
  description?: string;
  displayOrder?: number;
  isActive?: boolean;
  productCount?: number;
}

export interface DeviceModelItem {
  id: number;
  brandId: number;
  brandName: string;
  brandSlug?: string;
  productId?: number | null;
  modelName: string;
  slug: string;
  releaseYear?: number;
  isActive: boolean;
}

export interface CrossSellComboItem {
  comboId: number;
  mainProductId: number;
  companionSkuId: number;
  companionSkuCode: string;
  companionProductId: number;
  companionProductSlug: string;
  companionProductName: string;
  companionBrandName?: string;
  companionSkuName: string;
  thumbnailUrl?: string;
  discountType: 'PERCENTAGE' | 'FIXED_AMOUNT' | 'COMBO_PRICE';
  discountValue: number;
  originalPrice: number;
  comboUnitPrice: number;
  savingsAmount: number;
  maxQuantityPerOrder: number;
  availableQuantity: number;
  displayOrder?: number;
  isActive?: boolean;
}

export interface ProductSku {
  id: number;
  productId: number;
  skuCode: string;
  barcode?: string;
  name: string;
  variantAttributes: Record<string, string | number | boolean>;
  techSpecs: Record<string, string | number | boolean>;
  listPrice: number;
  salePrice: number;
  flashSalePrice?: number | null;
  flashSaleQuota?: number | null;
  flashSaleSold?: number | null;
  flashSaleRemaining?: number | null;
  weightGrams: number;
  thumbnailUrl?: string;
  isActive: boolean;
  availableQuantity?: number;
}

export interface ProductImage {
  id: number;
  productId: number;
  skuId?: number | null;
  imageUrl: string;
  altText?: string;
  colorLabel?: string | null;
  sourcePageUrl?: string | null;
  displayOrder: number;
  isPrimary: boolean;
}

export interface Product {
  id: number;
  categoryId: number;
  categoryName: string;
  categorySlug?: string;
  brandId: number;
  brandName: string;
  brandSlug?: string;
  name: string;
  slug: string;
  productType: ProductType;
  requiresSerial: boolean;
  warrantyMonths: number;
  vatRate: number;
  shortDescription: string;
  highlights?: string[];
  description?: string;
  thumbnailUrl: string;
  sourceUrl?: string | null;
  specifications: Record<string, string | number | boolean>;
  minPrice: number;
  maxPrice: number;
  flashSaleMinPrice?: number | null;
  ratingAvg: number;
  ratingCount: number;
  isActive?: boolean;
  totalAvailableStock?: number;
  skus: ProductSku[];
  images?: ProductImage[];
  compatibleDeviceNames?: string[];
}

export interface StoreInventory {
  id: number;
  storeId: number;
  storeCode: string;
  storeName: string;
  skuId: number;
  skuCode: string;
  barcode?: string;
  productName?: string;
  skuName: string;
  categoryName?: string;
  categorySlug?: string;
  brandName?: string;
  productType: ProductType;
  requiresSerial?: boolean;
  quantity: number;
  reservedQuantity: number;
  transferHoldQuantity: number;
  availableQuantity: number;
  lowStockThreshold: number;
  stockAlertLevel?: 'IN_STOCK' | 'LOW_STOCK' | 'OUT_OF_STOCK';
  updatedAt?: string;
}

export interface CartItem {
  id?: number;
  skuId: number;
  productId: number;
  productSlug?: string;
  productName: string;
  brandName?: string;
  skuName: string;
  skuCode: string;
  variantAttributes?: Record<string, string | number | boolean>;
  productType: ProductType;
  requiresSerial: boolean;
  unitPrice: number;
  regularSalePrice?: number;
  listPrice: number;
  quantity: number;
  selected: boolean;
  thumbnailUrl: string;
  chainAvailableQuantity?: number;
  isDiscontinued?: boolean;
  insufficientStock?: boolean;
  crossSellComboId?: number | null;
  isComboDiscountApplied?: boolean;
  comboSavingsAmount?: number;
  isFlashSaleApplied?: boolean;
  lineSubtotal?: number;
}

export interface CartBundle {
  cartId: number;
  userId: number;
  items: CartItem[];
  totalItemsCount: number;
  selectedItemsCount: number;
  selectedSubtotal: number;
  selectedComboSavings?: number;
  selectedSavings: number;
}

export interface AssignedSerialInfo {
  id: number;
  serialId: number;
  serialNumber: string;
  serialStatus: string;
  warrantyActivatedAt?: string;
  warrantyExpiresAt?: string;
  replacedByImei?: string | null;
  scannedAt?: string;
}

export interface OrderItem {
  id: number;
  skuId: number;
  productId?: number;
  skuCode?: string;
  productSlug?: string;
  thumbnailUrl?: string;
  productNameSnapshot: string;
  skuNameSnapshot: string;
  variantAttributesSnapshot?: Record<string, string | number | boolean>;
  requiresSerial: boolean;
  quantity: number;
  listPrice?: number;
  unitPrice: number;
  discountAmount?: number;
  vatRate?: number;
  vatAmount?: number;
  totalAmount: number;
  flashSaleItemId?: number | null;
  crossSellComboId?: number | null;
  activeSerialCount?: number;
  assignedImeis?: string[];
  serialDetails?: AssignedSerialInfo[];
}

export interface PaymentInfo {
  transactionCode: string;
  paymentProvider: string;
  status: string;
  amount: number;
  bankId?: string;
  bankAccountNo?: string;
  bankAccountName?: string;
  transferContent?: string;
  vietqrImageUrl?: string;
  expiresAt?: string;
  gatewayTransactionId?: string;
  paidAt?: string;
}

export interface ShipmentTrackingLogItem {
  id: number;
  webhookEventId?: string;
  carrierStatus: string;
  mappedStatus: string;
  locationDescription?: string;
  eventTime: string;
}

export interface ShipmentSummary {
  id: number;
  carrierCode: string;
  trackingCode: string;
  shippingLabelUrl?: string;
  totalWeightGrams: number;
  codCollectAmount: number;
  carrierShippingFee: number;
  shipmentStatus: string;
  pushedAt?: string;
  deliveredAt?: string;
  trackingLogs?: ShipmentTrackingLogItem[];
}

export interface VatInvoiceRecord {
  id: number;
  orderId: number;
  orderCode: string;
  buyerTaxCode: string;
  buyerCompanyName: string;
  buyerAddress?: string;
  receiverEmail?: string;
  provider?: string;
  invoiceTemplateCode?: string;
  invoiceSeries?: string;
  invoiceNumber?: string;
  taxAuthorityCode?: string;
  amountBeforeVat?: number;
  totalVatAmount?: number;
  totalAmountWithVat: number;
  vatBreakdown?: Array<Record<string, any>>;
  pdfDownloadUrl?: string;
  xmlDownloadUrl?: string;
  status: string;
  issuedAt?: string;
  emailSentAt?: string;
  errorMessage?: string;
  createdAt?: string;
}

export interface OrderHistoryEntry {
  id: number;
  fromStatus?: string | null;
  toStatus: string;
  changedByUserId?: number;
  changeSource: string;
  note?: string;
  createdAt: string;
}

export interface Order {
  id: number;
  orderCode: string;
  parentOrderId?: number | null;
  parentOrderCode?: string | null;
  isSplitParent?: boolean;
  orderChannel: OrderChannel;
  storeId: number;
  storeCode?: string;
  storeName: string;
  storeAddress: string;
  storeHotline?: string;
  storeLatitude?: number;
  storeLongitude?: number;
  userId?: number;
  customerName: string;
  customerPhone: string;
  customerEmail?: string;
  shippingProvince?: string;
  shippingDistrict?: string;
  shippingWard?: string;
  shippingStreetAddress?: string;
  shippingAddress?: string;
  shippingLatitude?: number;
  shippingLongitude?: number;
  distanceKm?: number;
  expectedPickupAt?: string;
  pickupHoldExpiresAt?: string;
  pickupCode?: string;
  paymentMethod: PaymentMethod;
  actualPaymentMethod?: 'CASH' | 'BANK_TRANSFER' | null;
  paymentConfirmedByUserId?: number | null;
  paymentConfirmedByName?: string | null;
  vietqrEligible?: boolean;
  paymentStatus: PaymentStatus;
  paymentExpiresAt?: string;
  paidAt?: string;
  orderStatus: OrderStatus;
  canCustomerCancel?: boolean;
  subtotalAmount: number;
  shippingFee: number;
  voucherId?: number | null;
  voucherDiscountAmount?: number;
  comboDiscountAmount?: number;
  loyaltyPointsRedeemed?: number;
  loyaltyDiscountAmount?: number;
  loyaltyPointsEarned?: number;
  totalVatAmount?: number;
  totalAmount: number;
  refundedAmount: number;
  requiresVatInvoice?: boolean;
  vatInvoice?: VatInvoiceRecord | null;
  shipment?: ShipmentSummary | null;
  note?: string;
  cancelReason?: string;
  cancelledAt?: string;
  completedAt?: string;
  createdAt: string;
  items: OrderItem[];
  paymentInfo?: PaymentInfo | null;
  histories?: OrderHistoryEntry[];
  subOrders?: Order[];
}

export interface StoreCartMatch {
  storeId: number;
  storeCode: string;
  storeName: string;
  storeAddress: string;
  distanceKm: number;
  canFulfillAllItems: boolean;
  matchedSkuCount: number;
  totalSkuCount: number;
  availableSkuIds: number[];
  availableSkuLabels: string[];
  missingSkuLabels: string[];
  estimatedShippingFee?: number;
}

export interface SplitCartSuggestionGroup {
  storeId: number;
  storeCode: string;
  storeName: string;
  storeAddress?: string;
  distanceKm: number;
  skuIds: number[];
  skuLabels: string[];
  allocatedItems?: Array<{ skuId: number; quantity: number }>;
  estimatedShippingFee?: number;
}

export interface FulfillmentEvaluation {
  chainHasEnoughStock: boolean;
  singleStoreCanFulfillAll: boolean;
  requiresSplitCartByStore: boolean;
  chainOutOfStockSkus: string[];
  recommendedStore?: StoreCartMatch | null;
  storeEvaluations: StoreCartMatch[];
  splitCartSuggestions: SplitCartSuggestionGroup[];
  totalEstimatedShippingFee?: number;
  guidanceMessage: string;
}

export interface WarrantyRecord {
  imei: string;
  orderCode?: string | null;
  productName: string;
  skuCode: string;
  variantName: string;
  variantAttributes: Record<string, string | number | boolean>;
  thumbnailUrl?: string;
  soldStoreName: string;
  soldStoreAddress: string;
  customerNameMasked: string;
  soldAt?: string;
  warrantyActivatedAt?: string;
  warrantyExpiresAt?: string;
  warrantyMonths: number;
  serialLifecycleStatus: string;
  effectiveWarrantyStatus: 'ACTIVE' | 'EXPIRED' | 'RETURNED_DEFECTIVE' | 'VOIDED_BY_RMA';
  statusLabel: string;
  remainingDays: number;
  replacedByImei?: string | null;
}

export interface ProductReview {
  id: number;
  productId: number;
  skuName: string;
  userId?: number;
  userFullName?: string;
  reviewerName?: string;
  rating: number;
  content: string;
  isVerifiedPurchase: boolean;
  createdAt: string;
}
