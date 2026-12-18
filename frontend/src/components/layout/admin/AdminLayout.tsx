import React, { useEffect, useState } from 'react';
import {
  Link,
  NavLink,
  Outlet,
  useLocation,
  useNavigate,
} from 'react-router-dom';
import {
  ArrowLeftRight,
  Award,
  BarChart3,
  Boxes,
  ClipboardList,
  ExternalLink,
  FileText,
  Layers,
  LogOut,
  Menu,
  MessageSquareWarning,
  Moon,
  PackagePlus,
  RefreshCcw,
  Settings,
  ShieldCheck,
  Smartphone,
  Store as StoreIcon,
  Sun,
  Ticket,
  UserCheck,
  Users,
  X,
} from 'lucide-react';
import { useAuthStore } from '@/store/useAuthStore';
import { useCatalogStore } from '@/store/useCatalogStore';
import { useUiStore } from '@/store/useUiStore';
import { ToastViewport, UserAvatar } from '@/components/ui/ToastViewport';

const ADMIN_NAV_GROUPS = [
  {
    groupLabel: 'Tổng quan & Tài chính',
    items: [
      { to: '/admin/dashboard', label: 'Báo cáo doanh thu', icon: BarChart3 },
      { to: '/admin/orders', label: 'Đơn hàng toàn chuỗi', icon: ClipboardList },
      { to: '/admin/vat-invoices', label: 'Hóa đơn điện tử VAT', icon: FileText },
      { to: '/admin/promotions', label: 'Voucher & Giờ vàng', icon: Ticket },
    ],
  },
  {
    groupLabel: 'Kho vận & Hậu mãi',
    items: [
      { to: '/admin/inventory', label: 'Tồn kho chi nhánh', icon: Boxes },
      { to: '/admin/transfers', label: 'Điều chuyển kho', icon: ArrowLeftRight },
      { to: '/admin/goods-receipts', label: 'Nhập kho NCC', icon: PackagePlus },
      { to: '/admin/rma', label: 'Đổi trả 30 ngày', icon: RefreshCcw },
      { to: '/admin/warranty', label: 'Bảo hành IMEI', icon: ShieldCheck },
    ],
  },
  {
    groupLabel: 'Danh mục & Đánh giá',
    items: [
      { to: '/admin/products', label: 'Sản phẩm & Mua kèm', icon: Smartphone },
      { to: '/admin/categories', label: 'Danh mục & Bộ lọc', icon: Layers },
      { to: '/admin/brands', label: 'Thương hiệu', icon: Award },
      { to: '/admin/reviews', label: 'Kiểm duyệt đánh giá', icon: MessageSquareWarning },
    ],
  },
  {
    groupLabel: 'Khách hàng & Hệ thống',
    items: [
      { to: '/admin/customers', label: 'Khách hàng 360°', icon: UserCheck },
      { to: '/admin/stores', label: 'Cửa hàng', icon: StoreIcon },
      { to: '/admin/staff', label: 'Nhân viên', icon: Users },
      { to: '/admin/settings', label: 'Hạng thẻ & Cấu hình', icon: Settings },
    ],
  },
];

export const AdminLayout: React.FC = () => {
  const navigate = useNavigate();
  const location = useLocation();
  const { user, logout, welcomePortalActive, dismissWelcomePortal } = useAuthStore();
  const fetchCatalog = useCatalogStore((s) => s.fetchCatalog);
  const { theme, toggleTheme, showToast } = useUiStore();
  const [mobileOpen, setMobileOpen] = useState(false);

  useEffect(() => {
    fetchCatalog();
  }, [fetchCatalog]);

  useEffect(() => {
    setMobileOpen(false);
  }, [location.pathname]);

  useEffect(() => {
    if (!welcomePortalActive) return;
    const t = setTimeout(() => dismissWelcomePortal(), 800);
    return () => clearTimeout(t);
  }, [welcomePortalActive, dismissWelcomePortal]);

  const allItems = ADMIN_NAV_GROUPS.flatMap((g) => g.items);
  const currentItem =
    allItems.find((item) => location.pathname.startsWith(item.to)) || allItems[0];

  const renderSidebarContent = () => (
    <div className="flex flex-col h-full bg-container border-r border-line">
      {/* Admin Brand */}
      <div className="p-4 border-b border-line flex items-center justify-between">
        <div className="flex items-center gap-2.5">
          <div className="w-9 h-9 rounded-xl bg-primary text-on-primary flex items-center justify-center shadow-button">
            <Smartphone className="w-4 h-4 text-accent" />
          </div>
          <div>
            <div className="text-meta font-extrabold text-fg leading-none">
              MobileStore
            </div>
            <div className="text-[11px] text-fg-muted font-medium mt-0.5">
              Quản trị hệ thống
            </div>
          </div>
        </div>
        <button
          type="button"
          onClick={() => setMobileOpen(false)}
          className="lg:hidden w-8 h-8 rounded-lg hover:bg-hover flex items-center justify-center text-fg-muted"
        >
          <X className="w-4 h-4" />
        </button>
      </div>

      {/* Grouped Navigation */}
      <nav className="flex-1 p-3 space-y-5 overflow-y-auto">
        {ADMIN_NAV_GROUPS.map((group) => (
          <div key={group.groupLabel} className="space-y-1">
            <div className="px-3 text-[11px] font-bold text-fg-subtle uppercase tracking-wider">
              {group.groupLabel}
            </div>
            {group.items.map((item) => {
              const Icon = item.icon;
              return (
                <NavLink
                  key={item.to}
                  to={item.to}
                  className={({ isActive }) =>
                    `flex items-center gap-3 px-3.5 py-2.5 rounded-xl text-caption font-semibold no-underline transition-colors ${
                      isActive
                        ? 'bg-primary text-on-primary shadow-sm'
                        : 'text-fg-muted hover:text-fg hover:bg-hover'
                    }`
                  }
                >
                  <Icon className="w-4 h-4 shrink-0" />
                  <span>{item.label}</span>
                </NavLink>
              );
            })}
          </div>
        ))}
      </nav>

      {/* Admin Profile & Logout */}
      <div className="p-3 border-t border-line space-y-2">
        <div className="flex items-center gap-2.5 px-2.5 py-2 rounded-xl bg-muted/50">
          <UserAvatar
            avatarUrl={user?.avatarUrl}
            fullName={user?.fullName}
            className="w-9 h-9 rounded-xl"
          />
          <div className="min-w-0 flex-1">
            <div className="text-caption font-bold text-fg truncate">
              {user?.fullName}
            </div>
            <div className="text-[11px] text-fg-muted truncate">
              Quản trị viên chuỗi
            </div>
          </div>
        </div>

        <button
          type="button"
          onClick={async () => {
            await logout();
            showToast('Đã đăng xuất khỏi trang quản trị.', 'info');
            navigate('/login', { replace: true });
          }}
          className="w-full flex items-center justify-center gap-2 h-9 px-3 rounded-xl border border-line bg-container hover:bg-danger-tint hover:text-danger hover:border-danger/30 text-caption font-semibold text-fg-muted transition-colors cursor-pointer"
        >
          <LogOut className="w-4 h-4" />
          <span>Đăng xuất</span>
        </button>
      </div>
    </div>
  );

  return (
    <div className="min-h-screen flex bg-layout text-fg">
      <ToastViewport />

      {/* Desktop Sidebar */}
      <aside className="hidden lg:block w-64 shrink-0 sticky top-0 h-screen">
        {renderSidebarContent()}
      </aside>

      {/* Mobile Drawer */}
      {mobileOpen && (
        <div
          className="lg:hidden fixed inset-0 z-50 bg-black/45 backdrop-blur-xs flex"
          onClick={() => setMobileOpen(false)}
        >
          <div
            className="w-72 max-w-[85vw] h-full"
            onClick={(e) => e.stopPropagation()}
          >
            {renderSidebarContent()}
          </div>
        </div>
      )}

      {/* Main Content */}
      <div className="flex-1 min-w-0 flex flex-col">
        <header className="sticky top-0 z-30 h-15 bg-container/95 backdrop-blur-md border-b border-line shadow-sm px-4 sm:px-6 flex items-center justify-between gap-3">
          <div className="flex items-center gap-3 min-w-0">
            <button
              type="button"
              onClick={() => setMobileOpen(true)}
              aria-label="Mở menu quản trị"
              aria-expanded={mobileOpen}
              className="lg:hidden w-10 h-10 rounded-xl border border-line bg-container hover:bg-hover flex items-center justify-center text-fg cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent-strong"
            >
              <Menu className="w-4 h-4" />
            </button>
            <div className="min-w-0">
              <div className="text-[11px] font-semibold text-fg-muted hidden sm:block">
                Hệ thống quản trị toàn chuỗi
              </div>
              <h1 className="m-0 text-section font-bold text-fg truncate">
                {currentItem.label}
              </h1>
            </div>
          </div>

          <div className="flex items-center gap-2 sm:gap-2.5 shrink-0">
            <span className="hidden md:inline-flex items-center gap-1.5 h-9 px-3 rounded-xl bg-accent-tint border border-accent-strong/25 text-caption font-semibold text-fg">
              <ShieldCheck className="w-3.5 h-3.5 text-accent-strong shrink-0" />
              <span>Quản trị viên</span>
            </span>

            <Link
              to="/"
              className="hidden sm:inline-flex items-center gap-1.5 h-9 px-3 rounded-xl border border-line bg-container hover:bg-hover text-caption font-semibold text-fg-muted hover:text-fg no-underline transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent-strong"
            >
              <span>Xem cửa hàng</span>
              <ExternalLink className="w-3.5 h-3.5" />
            </Link>

            <button
              type="button"
              onClick={toggleTheme}
              aria-label="Đổi chế độ sáng tối"
              className="w-9 h-9 rounded-xl border border-line bg-container hover:bg-hover flex items-center justify-center text-fg-muted hover:text-fg transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent-strong"
            >
              {theme === 'light' ? (
                <Moon className="w-4 h-4" />
              ) : (
                <Sun className="w-4 h-4 text-accent" />
              )}
            </button>
          </div>
        </header>

        <main className="flex-1 p-4 sm:p-6 max-w-[1440px] w-full mx-auto">
          <Outlet />
        </main>
      </div>
    </div>
  );
};
