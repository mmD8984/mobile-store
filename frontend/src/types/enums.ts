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
