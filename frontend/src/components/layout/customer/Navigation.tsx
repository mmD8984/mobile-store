import React, { useEffect, useMemo, useRef, useState } from 'react';
import { Link, useLocation, useSearchParams } from 'react-router-dom';
import { AnimatePresence, motion } from 'framer-motion';
import {
  Cable,
  ChevronDown,
  ChevronRight,
  Cpu,
  LayoutGrid,
  LocateFixed,
  LogIn,
  MapPin,
  Package,
  PhoneCall,
  ShieldCheck,
  Smartphone,
  Store as StoreIcon,
  User as UserIcon,
  X,
} from 'lucide-react';
import { ProductType } from '@/types/enums';
import { useCatalogStore } from '@/store/useCatalogStore';
import { useAuthStore } from '@/store/useAuthStore';
import { PRESET_LOCATIONS, useLocationStore } from '@/store/useLocationStore';
import { useUiStore } from '@/store/useUiStore';

export interface NavigationProps {
  mobileMenuOpen: boolean;
  onCloseMobileMenu: () => void;
}

export const Navigation: React.FC<NavigationProps> = ({
  mobileMenuOpen,
  onCloseMobileMenu,
}) => {
  const location = useLocation();
  const [searchParams] = useSearchParams();
  const user = useAuthStore((s) => s.user);
  const { categories, products } = useCatalogStore();
  const { locationLabel, isLocating, setCoordinates, detectBrowserGps } =
    useLocationStore();
  const showToast = useUiStore((s) => s.showToast);

  const [catMenuOpen, setCatMenuOpen] = useState(false);
  const [locMenuOpen, setLocMenuOpen] = useState(false);
  const catMenuRef = useRef<HTMLDivElement>(null);
  const locMenuRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    setCatMenuOpen(false);
    setLocMenuOpen(false);
    onCloseMobileMenu();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [location.pathname, location.search]);

  useEffect(() => {
    const handleOutside = (e: MouseEvent) => {
      if (
        catMenuRef.current &&
        !catMenuRef.current.contains(e.target as Node)
      ) {
        setCatMenuOpen(false);
      }
      if (
        locMenuRef.current &&
        !locMenuRef.current.contains(e.target as Node)
      ) {
        setLocMenuOpen(false);
      }
    };
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        setCatMenuOpen(false);
        setLocMenuOpen(false);
        onCloseMobileMenu();
      }
    };
    document.addEventListener('mousedown', handleOutside);
    document.addEventListener('keydown', handleKeyDown);
    return () => {
      document.removeEventListener('mousedown', handleOutside);
      document.removeEventListener('keydown', handleKeyDown);
    };
  }, [onCloseMobileMenu]);

  // Xây dựng cây danh mục thực tế từ CSDL
  const categoryGroups = useMemo(() => {
    const countBySlug = new Map<string, number>();
    for (const p of products) {
      if (p.categorySlug) {
        countBySlug.set(
          p.categorySlug,
          (countBySlug.get(p.categorySlug) || 0) + 1
        );
      }
    }

    const groups: Array<{
      type: ProductType;
      rootSlug: string;
      label: string;
      icon: React.ElementType;
      total: number;
      subcategories: Array<{ id: number; name: string; slug: string; count: number }>;
    }> = [
      {
        type: 'PHONE',
        rootSlug: 'dien-thoai',
        label: 'Điện thoại di động',
        icon: Smartphone,
        total: products.filter((p) => p.productType === 'PHONE').length,
        subcategories: [],
      },
      {
        type: 'ACCESSORY',
        rootSlug: 'phu-kien',
        label: 'Phụ kiện chính hãng',
        icon: Cable,
        total: products.filter((p) => p.productType === 'ACCESSORY').length,
        subcategories: [],
      },
      {
        type: 'COMPONENT',
        rootSlug: 'linh-kien',
        label: 'Linh kiện thay thế',
        icon: Cpu,
        total: products.filter((p) => p.productType === 'COMPONENT').length,
        subcategories: [],
      },
    ];

    for (const group of groups) {
      const root = categories.find((c) => c.slug === group.rootSlug);
      if (root) {
        group.subcategories = categories
          .filter(
            (c) => c.parentId === root.id && (countBySlug.get(c.slug) || 0) > 0
          )
          .map((c) => ({
            id: c.id,
            name: c.name,
            slug: c.slug,
            count: countBySlug.get(c.slug) || 0,
          }));
      }
    }

    return groups;
  }, [categories, products]);

  const activeType = searchParams.get('type') || 'ALL';
  const activeCat = searchParams.get('cat') || 'ALL';
  const isHomePath = location.pathname === '/';

  const navItems = [
    {
      label: 'Tất cả sản phẩm',
      to: '/',
      icon: LayoutGrid,
      active: isHomePath && activeType === 'ALL' && activeCat === 'ALL',
    },
    {
      label: 'Điện thoại',
      to: '/?type=PHONE',
      icon: Smartphone,
      active: isHomePath && activeType === 'PHONE',
    },
    {
      label: 'Phụ kiện',
      to: '/?type=ACCESSORY',
      icon: Cable,
      active: isHomePath && activeType === 'ACCESSORY',
    },
    {
      label: 'Linh kiện',
      to: '/?type=COMPONENT',
      icon: Cpu,
      active: isHomePath && activeType === 'COMPONENT',
    },
    {
      label: 'Cửa hàng gần bạn',
      to: '/stores',
      icon: StoreIcon,
      active: location.pathname.startsWith('/stores'),
    },
    {
      label: 'Bảo hành IMEI',
      to: '/warranty',
      icon: ShieldCheck,
      active: location.pathname.startsWith('/warranty'),
    },
    ...(user?.role === 'CUSTOMER'
      ? [
          {
            label: 'Đơn hàng',
            to: '/orders',
            icon: Package,
            active: location.pathname.startsWith('/orders'),
          },
        ]
      : []),
  ];

  return (
    <>
      {/* =================================================================== */}
      {/* HÀNG ĐIỀU HƯỚNG MÁY TÍNH (DESKTOP NAVIGATION ROW)                   */}
      {/* =================================================================== */}
      <nav
        aria-label="Điều hướng danh mục chính"
        className="hidden md:block border-t border-line/80 bg-muted/35"
      >
        <div className="max-w-7xl mx-auto px-4 sm:px-6 h-11 flex items-center justify-between gap-3">
          <div className="flex items-center gap-1.5 min-w-0">
            {/* Nút mở Mega-Menu Danh mục sản phẩm */}
            <div className="relative shrink-0 mr-1" ref={catMenuRef}>
              <button
                type="button"
                onClick={() => setCatMenuOpen((v) => !v)}
                aria-expanded={catMenuOpen}
                aria-haspopup="true"
                className={`inline-flex items-center gap-2 h-8 px-3.5 rounded-xl text-caption font-bold transition-all cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent-strong ${
                  catMenuOpen
                    ? 'bg-primary text-on-primary shadow-sm'
                    : 'bg-container border border-line-strong text-fg hover:border-fg/40'
                }`}
              >
                <LayoutGrid className="w-3.5 h-3.5 text-accent-strong shrink-0" />
                <span>Danh mục</span>
                <ChevronDown
                  className={`w-3.5 h-3.5 transition-transform duration-150 ${
                    catMenuOpen ? 'rotate-180' : ''
                  }`}
                />
              </button>

              <AnimatePresence>
                {catMenuOpen && (
                  <motion.div
                    initial={{ opacity: 0, y: 6 }}
                    animate={{ opacity: 1, y: 0 }}
                    exit={{ opacity: 0, y: 4 }}
                    transition={{ duration: 0.16, ease: [0.16, 1, 0.3, 1] }}
                    className="absolute left-0 top-[calc(100%+8px)] w-[660px] lg:w-[740px] rounded-2xl border border-line bg-container shadow-pop p-4 z-50 grid grid-cols-3 gap-4"
                  >
                    {categoryGroups.map((group) => {
                      const GroupIcon = group.icon;
                      return (
                        <div key={group.type} className="space-y-2">
                          <Link
                            to={`/?type=${group.type}`}
                            onClick={() => setCatMenuOpen(false)}
                            className="flex items-center justify-between px-2.5 py-2 rounded-xl bg-muted/70 hover:bg-accent-tint text-caption font-bold text-fg no-underline transition-colors"
                          >
                            <span className="flex items-center gap-2 truncate">
                              <GroupIcon className="w-4 h-4 text-accent-strong shrink-0" />
                              <span className="truncate">{group.label}</span>
                            </span>
                            <span className="mono text-[11px] px-1.5 py-0.2 rounded bg-container border border-line text-fg-muted">
                              {group.total}
                            </span>
                          </Link>

                          <div className="space-y-0.5 pl-1">
                            {group.subcategories.map((sub) => {
                              const isSubActive = activeCat === sub.slug;
                              return (
                                <Link
                                  key={sub.id}
                                  to={`/?type=${group.type}&cat=${encodeURIComponent(
                                    sub.slug
                                  )}`}
                                  onClick={() => setCatMenuOpen(false)}
                                  className={`flex items-center justify-between px-2.5 py-1.5 rounded-lg text-[12px] no-underline transition-colors ${
                                    isSubActive
                                      ? 'bg-accent-tint text-fg font-semibold'
                                      : 'text-fg-muted hover:text-fg hover:bg-hover'
                                  }`}
                                >
                                  <span className="truncate">{sub.name}</span>
                                  <span className="mono text-[10.5px] text-fg-subtle">
                                    {sub.count}
                                  </span>
                                </Link>
                              );
                            })}
                          </div>
                        </div>
                      );
                    })}
                  </motion.div>
                )}
              </AnimatePresence>
            </div>

            {/* Danh sách liên kết điều hướng ngang */}
            <div className="flex items-center gap-1 overflow-x-auto no-scrollbar">
              {navItems.map((item) => {
                const Icon = item.icon;
                return (
                  <Link
                    key={item.to}
                    to={item.to}
                    aria-current={item.active ? 'page' : undefined}
                    className={`inline-flex items-center gap-1.5 h-8 px-3 rounded-xl text-caption font-semibold whitespace-nowrap no-underline transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent-strong ${
                      item.active
                        ? 'bg-primary text-on-primary shadow-sm'
                        : 'text-fg-muted hover:text-fg hover:bg-hover'
                    }`}
                  >
                    <Icon
                      className={`w-3.5 h-3.5 shrink-0 ${
                        item.active ? 'text-accent' : 'text-fg-subtle'
                      }`}
                    />
                    <span>{item.label}</span>
                  </Link>
                );
              })}
            </div>
          </div>

          {/* Khu vực chọn vị trí xem tồn kho gần khách hàng */}
          <div className="relative shrink-0" ref={locMenuRef}>
            <button
              type="button"
              onClick={() => setLocMenuOpen((v) => !v)}
              aria-expanded={locMenuOpen}
              aria-haspopup="true"
              className="inline-flex items-center gap-1.5 h-8 px-2.5 rounded-xl border border-line bg-container hover:bg-hover text-[12px] font-medium text-fg transition-colors cursor-pointer max-w-[240px] lg:max-w-[280px] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent-strong"
            >
              <MapPin className="w-3.5 h-3.5 text-accent-strong shrink-0" />
              <span className="truncate">{locationLabel}</span>
              <ChevronDown className="w-3.5 h-3.5 text-fg-subtle shrink-0" />
            </button>

            <AnimatePresence>
              {locMenuOpen && (
                <motion.div
                  initial={{ opacity: 0, y: 6 }}
                  animate={{ opacity: 1, y: 0 }}
                  exit={{ opacity: 0, y: 4 }}
                  transition={{ duration: 0.15 }}
                  className="absolute right-0 top-[calc(100%+8px)] w-80 rounded-2xl border border-line bg-container shadow-pop p-3 z-50 space-y-2"
                >
                  <div className="flex items-center justify-between">
                    <span className="text-caption font-bold text-fg">
                      Khu vực xem tồn kho gần bạn
                    </span>
                    <button
                      type="button"
                      disabled={isLocating}
                      onClick={() => {
                        detectBrowserGps();
                        setLocMenuOpen(false);
                      }}
                      className="inline-flex items-center gap-1 text-[11.5px] font-semibold text-accent-strong hover:underline cursor-pointer"
                    >
                      <LocateFixed className="w-3.5 h-3.5" />
                      <span>
                        {isLocating ? 'Đang định vị...' : 'Vị trí của tôi'}
                      </span>
                    </button>
                  </div>
                  <div className="space-y-1 pt-1">
                    {PRESET_LOCATIONS.map((loc) => (
                      <button
                        key={loc.label}
                        type="button"
                        onClick={() => {
                          setCoordinates(loc.latitude, loc.longitude, loc.label);
                          setLocMenuOpen(false);
                          showToast(`Đã chọn khu vực: ${loc.label}`, 'info');
                        }}
                        className={`w-full text-left px-3 py-2 rounded-xl text-caption transition-colors cursor-pointer ${
                          locationLabel === loc.label
                            ? 'bg-accent-tint text-accent-strong font-semibold'
                            : 'hover:bg-hover text-fg'
                        }`}
                      >
                        {loc.label}
                      </button>
                    ))}
                  </div>
                </motion.div>
              )}
            </AnimatePresence>
          </div>
        </div>
      </nav>

      {/* =================================================================== */}
      {/* DRAWER MENU TRÊN ĐIỆN THOẠI (MOBILE SLIDE-OVER DRAWER)              */}
      {/* =================================================================== */}
      <AnimatePresence>
        {mobileMenuOpen && (
          <div className="md:hidden fixed inset-0 z-50 flex">
            <motion.div
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              transition={{ duration: 0.18 }}
              onClick={onCloseMobileMenu}
              className="fixed inset-0 bg-black/50 backdrop-blur-sm"
            />

            <motion.aside
              aria-label="Menu điều hướng di động"
              initial={{ x: '-100%' }}
              animate={{ x: 0 }}
              exit={{ x: '-100%' }}
              transition={{ duration: 0.22, ease: [0.16, 1, 0.3, 1] }}
              className="relative z-10 w-[84vw] max-w-[340px] h-full bg-container border-r border-line flex flex-col overflow-y-auto"
            >
              {/* Drawer Header */}
              <div className="p-4 border-b border-line flex items-center justify-between gap-2 sticky top-0 bg-container z-10">
                <div className="flex items-center gap-2.5">
                  <div className="w-9 h-9 rounded-xl bg-primary text-on-primary flex items-center justify-center shadow-button">
                    <Smartphone className="w-4 h-4 text-accent" />
                  </div>
                  <div>
                    <div className="font-extrabold text-meta text-fg leading-none">
                      MobileStore
                    </div>
                    <div className="text-[11px] text-fg-muted mt-0.5">
                      Danh mục &amp; Tiện ích
                    </div>
                  </div>
                </div>
                <button
                  type="button"
                  onClick={onCloseMobileMenu}
                  aria-label="Đóng menu"
                  className="w-10 h-10 rounded-xl border border-line bg-muted/50 hover:bg-hover flex items-center justify-center text-fg cursor-pointer"
                >
                  <X className="w-4 h-4" />
                </button>
              </div>

              {/* Khu vực định vị trên di động */}
              <div className="p-3.5 border-b border-line bg-muted/30 space-y-2">
                <div className="flex items-center justify-between">
                  <span className="text-[11.5px] font-bold text-fg flex items-center gap-1.5">
                    <MapPin className="w-3.5 h-3.5 text-accent-strong" />
                    <span>Khu vực xem tồn kho</span>
                  </span>
                  <button
                    type="button"
                    disabled={isLocating}
                    onClick={() => detectBrowserGps()}
                    className="inline-flex items-center gap-1 text-[11.5px] font-semibold text-accent-strong cursor-pointer"
                  >
                    <LocateFixed className="w-3.5 h-3.5" />
                    <span>{isLocating ? 'Đang dò...' : 'Lấy GPS'}</span>
                  </button>
                </div>
                <select
                  aria-label="Chọn khu vực xem tồn kho"
                  value={locationLabel}
                  onChange={(e) => {
                    const found = PRESET_LOCATIONS.find(
                      (loc) => loc.label === e.target.value
                    );
                    if (found) {
                      setCoordinates(
                        found.latitude,
                        found.longitude,
                        found.label
                      );
                      showToast(`Đã chọn khu vực: ${found.label}`, 'info');
                    }
                  }}
                  className="w-full h-10 px-3 rounded-xl border border-line bg-container text-caption font-medium text-fg outline-none"
                >
                  {PRESET_LOCATIONS.map((loc) => (
                    <option key={loc.label} value={loc.label}>
                      {loc.label}
                    </option>
                  ))}
                </select>
              </div>

              {/* Điều hướng chính */}
              <div className="p-3 space-y-4 flex-1">
                <div className="space-y-1">
                  <div className="px-2.5 text-[11px] font-bold uppercase tracking-wider text-fg-subtle">
                    Điều hướng nhanh
                  </div>
                  {navItems.map((item) => {
                    const Icon = item.icon;
                    return (
                      <Link
                        key={item.to}
                        to={item.to}
                        onClick={onCloseMobileMenu}
                        className={`flex items-center justify-between px-3 py-2.5 rounded-xl text-meta font-semibold no-underline transition-colors ${
                          item.active
                            ? 'bg-primary text-on-primary'
                            : 'text-fg hover:bg-hover'
                        }`}
                      >
                        <span className="flex items-center gap-2.5">
                          <Icon
                            className={`w-4 h-4 ${
                              item.active ? 'text-accent' : 'text-accent-strong'
                            }`}
                          />
                          <span>{item.label}</span>
                        </span>
                        <ChevronRight className="w-4 h-4 opacity-60" />
                      </Link>
                    );
                  })}
                </div>

                {/* Chuyên mục chi tiết */}
                {categoryGroups.map((group) => (
                  <div key={group.type} className="space-y-1">
                    <div className="px-2.5 text-[11px] font-bold uppercase tracking-wider text-fg-subtle">
                      {group.label} ({group.total})
                    </div>
                    <div className="grid grid-cols-1 gap-1">
                      {group.subcategories.map((sub) => (
                        <Link
                          key={sub.id}
                          to={`/?type=${group.type}&cat=${encodeURIComponent(
                            sub.slug
                          )}`}
                          onClick={onCloseMobileMenu}
                          className={`flex items-center justify-between px-3 py-2 rounded-xl text-caption no-underline transition-colors ${
                            activeCat === sub.slug
                              ? 'bg-accent-tint text-fg font-semibold'
                              : 'text-fg-muted hover:text-fg hover:bg-hover'
                          }`}
                        >
                          <span className="truncate">{sub.name}</span>
                          <span className="mono text-[11px] text-fg-subtle">
                            {sub.count}
                          </span>
                        </Link>
                      ))}
                    </div>
                  </div>
                ))}
              </div>

              {/* Chân Drawer: Tài khoản & Tổng đài */}
              <div className="p-3.5 border-t border-line bg-muted/30 space-y-2.5">
                {!user ? (
                  <Link
                    to="/login"
                    onClick={onCloseMobileMenu}
                    className="w-full h-11 rounded-xl bg-primary text-on-primary text-caption font-semibold no-underline flex items-center justify-center gap-2 shadow-button"
                  >
                    <LogIn className="w-4 h-4 text-accent" />
                    <span>Đăng nhập / Đăng ký</span>
                  </Link>
                ) : (
                  <Link
                    to={user.role === 'CUSTOMER' ? '/account' : '/'}
                    onClick={onCloseMobileMenu}
                    className="w-full px-3 py-2.5 rounded-xl border border-line bg-container text-caption font-semibold text-fg no-underline flex items-center gap-2"
                  >
                    <UserIcon className="w-4 h-4 text-accent-strong" />
                    <span className="truncate">{user.fullName}</span>
                  </Link>
                )}

                <div className="flex items-center justify-center gap-1.5 text-[12px] text-fg-muted">
                  <PhoneCall className="w-3.5 h-3.5 text-accent-strong" />
                  <span>
                    Tổng đài miễn phí: <strong className="text-fg">1800 6868</strong>
                  </span>
                </div>
              </div>
            </motion.aside>
          </div>
        )}
      </AnimatePresence>
    </>
  );
};
