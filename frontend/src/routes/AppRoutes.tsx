import React from 'react';
import { Navigate, Route, Routes } from 'react-router-dom';
import { ProtectedRoute } from '@/components/auth/ProtectedRoute';
import { CustomerLayout } from '@/components/layout/customer/CustomerLayout';
import { StaffLayout } from '@/components/layout/staff/StaffLayout';
import { AdminLayout } from '@/components/layout/admin/AdminLayout';

// Khu vực xác thực dùng chung
import { LoginPage } from '@/pages/storefront/LoginPage';

// Khu vực Khách hàng (Storefront)
import { HomePage } from '@/pages/storefront/HomePage';
import { ProductDetailPage } from '@/pages/storefront/ProductDetailPage';
import { StoreLocatorPage } from '@/pages/storefront/StoreLocatorPage';
import { WarrantyLookupPage } from '@/pages/storefront/WarrantyLookupPage';
import { CartAndCheckoutPage } from '@/pages/storefront/CartAndCheckoutPage';
import { CustomerOrdersPage } from '@/pages/storefront/CustomerOrdersPage';
import { AccountProfilePage } from '@/pages/storefront/AccountProfilePage';

// Khu vực Nhân viên chi nhánh (/staff/*)
import { StaffPosPage } from '@/pages/staff/StaffPosPage';
import { StaffOrdersPage } from '@/pages/staff/StaffOrdersPage';
import { StaffInventoryPage } from '@/pages/staff/StaffInventoryPage';
import { StaffTransfersPage } from '@/pages/staff/StaffTransfersPage';
import { StaffGoodsReceiptsPage } from '@/pages/staff/StaffGoodsReceiptsPage';
import { StaffRmaPage } from '@/pages/staff/StaffRmaPage';
import { StaffWarrantyPage } from '@/pages/staff/StaffWarrantyPage';

// Khu vực Quản trị Admin (/admin/*)
import { AdminDashboardPage } from '@/pages/admin/AdminDashboardPage';
import { AdminOrdersPage } from '@/pages/admin/AdminOrdersPage';
import { AdminVatInvoicesPage } from '@/pages/admin/AdminVatInvoicesPage';
import { AdminPromotionsPage } from '@/pages/admin/AdminPromotionsPage';
import { AdminProductsPage } from '@/pages/admin/AdminProductsPage';
import { AdminCategoriesPage } from '@/pages/admin/AdminCategoriesPage';
import { AdminBrandsPage } from '@/pages/admin/AdminBrandsPage';
import { AdminReviewsPage } from '@/pages/admin/AdminReviewsPage';
import { AdminInventoryPage } from '@/pages/admin/AdminInventoryPage';
import { AdminTransfersPage } from '@/pages/admin/AdminTransfersPage';
import { AdminGoodsReceiptsPage } from '@/pages/admin/AdminGoodsReceiptsPage';
import { AdminRmaPage } from '@/pages/admin/AdminRmaPage';
import { AdminWarrantyPage } from '@/pages/admin/AdminWarrantyPage';
import { AdminCustomersPage } from '@/pages/admin/AdminCustomersPage';
import { AdminStoresPage } from '@/pages/admin/AdminStoresPage';
import { AdminStaffPage } from '@/pages/admin/AdminStaffPage';
import { AdminSettingsPage } from '@/pages/admin/AdminSettingsPage';

export const AppRoutes: React.FC = () => {
  return (
    <Routes>
      {/* Trang đăng nhập */}
      <Route path="/login" element={<LoginPage />} />

      {/* 1. Khu vực Khách hàng */}
      <Route element={<CustomerLayout />}>
        <Route path="/" element={<HomePage />} />
        <Route path="/products/:slug" element={<ProductDetailPage />} />
        <Route path="/stores" element={<StoreLocatorPage />} />
        <Route path="/warranty" element={<WarrantyLookupPage />} />

        <Route
          path="/cart"
          element={
            <ProtectedRoute allowedRoles={['CUSTOMER']}>
              <CartAndCheckoutPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="/orders"
          element={
            <ProtectedRoute allowedRoles={['CUSTOMER']}>
              <CustomerOrdersPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="/account"
          element={
            <ProtectedRoute allowedRoles={['CUSTOMER']}>
              <AccountProfilePage />
            </ProtectedRoute>
          }
        />

        {/* Điều hướng tương thích đường dẫn cũ */}
        <Route path="/my-orders" element={<Navigate to="/orders" replace />} />
        <Route path="/profile" element={<Navigate to="/account" replace />} />
        <Route path="/home" element={<Navigate to="/" replace />} />
      </Route>

      {/* 2. Khu vực Nhân viên cửa hàng */}
      <Route
        path="/staff"
        element={
          <ProtectedRoute allowedRoles={['STAFF']}>
            <StaffLayout />
          </ProtectedRoute>
        }
      >
        <Route index element={<Navigate to="/staff/pos" replace />} />
        <Route path="pos" element={<StaffPosPage />} />
        <Route path="orders" element={<StaffOrdersPage />} />
        <Route path="inventory" element={<StaffInventoryPage />} />
        <Route path="transfers" element={<StaffTransfersPage />} />
        <Route path="goods-receipts" element={<StaffGoodsReceiptsPage />} />
        <Route path="rma" element={<StaffRmaPage />} />
        <Route path="warranty" element={<StaffWarrantyPage />} />
        <Route path="*" element={<Navigate to="/staff/pos" replace />} />
      </Route>

      {/* 3. Khu vực Quản trị Admin */}
      <Route
        path="/admin"
        element={
          <ProtectedRoute allowedRoles={['ADMIN']}>
            <AdminLayout />
          </ProtectedRoute>
        }
      >
        <Route index element={<Navigate to="/admin/dashboard" replace />} />
        <Route path="dashboard" element={<AdminDashboardPage />} />
        <Route path="orders" element={<AdminOrdersPage />} />
        <Route path="vat-invoices" element={<AdminVatInvoicesPage />} />
        <Route path="promotions" element={<AdminPromotionsPage />} />
        <Route path="products" element={<AdminProductsPage />} />
        <Route path="categories" element={<AdminCategoriesPage />} />
        <Route path="brands" element={<AdminBrandsPage />} />
        <Route path="reviews" element={<AdminReviewsPage />} />
        <Route path="inventory" element={<AdminInventoryPage />} />
        <Route path="transfers" element={<AdminTransfersPage />} />
        <Route path="goods-receipts" element={<AdminGoodsReceiptsPage />} />
        <Route path="rma" element={<AdminRmaPage />} />
        <Route path="warranty" element={<AdminWarrantyPage />} />
        <Route path="customers" element={<AdminCustomersPage />} />
        <Route path="stores" element={<AdminStoresPage />} />
        <Route path="staff" element={<AdminStaffPage />} />
        <Route path="settings" element={<AdminSettingsPage />} />
        <Route path="*" element={<Navigate to="/admin/dashboard" replace />} />
      </Route>

      {/* Mặc định */}
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
};
