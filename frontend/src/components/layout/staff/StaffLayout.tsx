import React, { useEffect, useState } from 'react';
import {
  NavLink,
  Link,
  Outlet,
  useLocation,
  useNavigate,
} from 'react-router-dom';
import {
  ArrowLeftRight,
  Boxes,
  Calculator,
  ClipboardList,
  ExternalLink,
  LogOut,
  Menu,
  Moon,
  PackagePlus,
  RefreshCcw,
  ShieldCheck,
  Store as StoreIcon,
  Sun,
  X,
} from 'lucide-react';
import { useAuthStore } from '@/store/useAuthStore';
import { useCatalogStore } from '@/store/useCatalogStore';
import { useUiStore } from '@/store/useUiStore';
import { ToastViewport, UserAvatar } from '@/components/ui/ToastViewport';

const STAFF_NAV_ITEMS = [
  {
    to: '/staff/pos',
    label: 'Bán tại quầy',
    icon: Calculator,
  },
  {
    to: '/staff/orders',
    label: 'Đơn hàng',
    icon: ClipboardList,
  },
  {
    to: '/staff/inventory',
    label: 'Tồn kho',
    icon: Boxes,
  },
  {
    to: '/staff/transfers',
    label: 'Điều chuyển kho',
    icon: ArrowLeftRight,
  },
  {
    to: '/staff/goods-receipts',
    label: 'Nhập kho',
    icon: PackagePlus,
  },
  {
    to: '/staff/rma',
    label: 'Đổi trả 30 ngày',
    icon: RefreshCcw,
  },
  {
    to: '/staff/warranty',
    label: 'Tra cứu bảo hành',
    icon: ShieldCheck,
  },
];

export const StaffLayout: React.FC = () => {
  const navigate = useNavigate();
  const location = useLocation();
  const { user, logout, welcomePortalActive, dismissWelcomePortal } = useAuthStore();
  const { stores, fetchCatalog } = useCatalogStore();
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

  const assignedStore =
    stores.find((s) => s.id === user?.storeId) || null;
  const branchLabel =
    assignedStore?.name || user?.storeName || 'Cửa hàng làm việc';

  const currentItem =
    STAFF_NAV_ITEMS.find((item) => location.pathname.startsWith(item.to)) ||
    STAFF_NAV_ITEMS[0];

  const renderSidebarContent = () => (
    <div className="flex flex-col h-full bg-container border-r border-line">
      {/* Workspace Brand */}
      <div className="p-4 border-b border-line space-y-3">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2.5">
            <div className="w-9 h-9 rounded-xl bg-primary text-on-primary flex items-center justify-center font-extrabold text-caption shadow-button">
              MS
            </div>
            <div>
              <div className="text-meta font-extrabold text-fg leading-none">
                MobileStore
              </div>
              <div className="text-[11px] text-fg-muted font-medium mt-0.5">
                Nghiệp vụ cửa hàng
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

        <div className="rounded-2xl bg-accent-tint border border-accent-strong/25 px-3 py-2.5 flex items-start gap-2">
          <StoreIcon className="w-4 h-4 text-accent-strong shrink-0 mt-0.5" />
          <div className="min-w-0">
            <div className="text-[11px] font-semibold text-accent-strong uppercase tracking-wide">
              Chi nhánh phụ trách
            </div>
            <div className="text-caption font-bold text-fg truncate">
              {branchLabel}
            </div>
          </div>
        </div>
      </div>

      {/* Navigation */}
      <nav className="flex-1 p-3 space-y-1 overflow-y-auto">
        {STAFF_NAV_ITEMS.map((item) => {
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
      </nav>

      {/* Staff Profile & Logout */}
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
              {user?.jobTitle || 'Nhân viên bán hàng'}
              {user?.employeeCode ? ` • ${user.employeeCode}` : ''}
            </div>
          </div>
        </div>

        <button
          type="button"
          onClick={async () => {
            await logout();
            showToast('Đã đăng xuất khỏi khu vực nhân viên.', 'info');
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
              aria-label="Mở menu nhân viên"
              aria-expanded={mobileOpen}
              className="lg:hidden w-10 h-10 rounded-xl border border-line bg-container hover:bg-hover flex items-center justify-center text-fg cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent-strong"
            >
              <Menu className="w-4 h-4" />
            </button>
            <div className="min-w-0">
              <div className="text-[11px] font-semibold text-fg-muted hidden sm:block">
                Không gian nhân viên cửa hàng
              </div>
              <h1 className="m-0 text-section font-bold text-fg truncate">
                {currentItem.label}
              </h1>
            </div>
          </div>

          <div className="flex items-center gap-2 sm:gap-2.5 shrink-0">
            <span className="hidden md:inline-flex items-center gap-1.5 h-9 px-3 rounded-xl bg-accent-tint border border-accent-strong/25 text-caption font-semibold text-fg max-w-[260px]">
              <StoreIcon className="w-3.5 h-3.5 text-accent-strong shrink-0" />
              <span className="truncate">{branchLabel}</span>
            </span>

            <Link
              to="/"
              className="hidden sm:inline-flex items-center gap-1.5 h-9 px-3 rounded-xl border border-line bg-container hover:bg-hover text-caption font-semibold text-fg-muted hover:text-fg no-underline transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent-strong"
            >
              <span>Trang mua sắm</span>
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
