/**
 * Các kiểu liệt kê (Enumerations) đồng bộ 100% với PostgreSQL (mobile_store_db) & Spring Boot Backend
 */

export type RoleType = 'CUSTOMER' | 'STAFF' | 'ADMIN';

export type UserStatus = 'ACTIVE' | 'LOCKED' | 'INACTIVE';

export type ProductType = 'PHONE' | 'COMPONENT' | 'ACCESSORY';

export type OrderChannel = 'DELIVERY' | 'CLICK_AND_COLLECT' | 'IN_STORE_POS';

export type OrderStatus =
  | 'PENDING'
  | 'CONFIRMED'
  | 'PREPARING'
  | 'READY_FOR_PICKUP'
  | 'SHIPPING'
  | 'DELIVERY_FAILED'
  | 'COMPLETED'
  | 'CANCELLED'
  | 'RETURNED_RMA';

export type PaymentMethod = 'COD' | 'VIETQR' | 'CASH';

export type PaymentStatus =
  | 'UNPAID'
  | 'PENDING'
  | 'PAID'
  | 'FAILED'
  | 'REFUND_PENDING'
  | 'PARTIALLY_REFUNDED'
  | 'REFUNDED';

export type SerialLifecycleStatus =
  | 'IN_STOCK'
  | 'RESERVED_ORDER'
  | 'SHIPPING_WITH_ORDER'
  | 'SOLD'
  | 'RETURNED_DEFECTIVE'
  | 'IN_TRANSIT'
  | 'WARRANTY_VENDOR'
  | 'RETURNED_TO_SUPPLIER';
