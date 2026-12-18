import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { Menu, Moon, Smartphone, Sun } from 'lucide-react';
import { useUiStore } from '@/store/useUiStore';
import { SearchBar } from './SearchBar';
import { AccountMenu } from './AccountMenu';
import { CartButton } from './CartButton';
import { Navigation } from './Navigation';
import { NotificationBell } from './NotificationBell';

export const Header: React.FC = () => {
  const { theme, toggleTheme } = useUiStore();
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);

  return (
    <header className="sticky top-0 z-40 bg-container/95 backdrop-blur-md border-b border-line shadow-sm">
      {/* Hàng 1 (Hàng chính): Nút Menu di động + Logo + Ô Tìm kiếm trung tâm + Thao tác cá nhân */}
      <div className="max-w-7xl mx-auto px-3 sm:px-6 h-14 md:h-16 flex items-center justify-between gap-2 sm:gap-4">
        {/* Cụm trái: Nút mở menu trên điện thoại + Logo thương hiệu */}
        <div className="flex items-center gap-2 shrink-0">
          <button
            type="button"
            onClick={() => setMobileMenuOpen(true)}
            aria-label="Mở danh mục và menu điều hướng"
            aria-expanded={mobileMenuOpen}
            className="md:hidden w-10 h-10 rounded-xl border border-line bg-muted/50 hover:bg-hover flex items-center justify-center text-fg transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent-strong"
          >
            <Menu className="w-5 h-5" />
          </button>

          <Link
            to="/"
            className="inline-flex items-center gap-2.5 shrink-0 no-underline group focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent-strong rounded-xl"
          >
            <div className="w-9 h-9 sm:w-10 sm:h-10 rounded-2xl bg-primary text-on-primary flex items-center justify-center shadow-button group-hover:scale-[1.03] transition-transform">
              <Smartphone className="w-5 h-5 text-accent" />
            </div>
            <div>
              <span className="block text-[16px] sm:text-section font-extrabold tracking-tight text-fg leading-none">
                MobileStore
              </span>
              <span className="hidden xs:block sm:block text-[11px] text-fg-muted font-medium mt-0.5">
                Điện thoại &amp; Phụ kiện
              </span>
            </div>
          </Link>
        </div>

        {/* Cụm giữa (Máy tính & Máy tính bảng): Ô tìm kiếm sản phẩm nổi bật */}
        <div className="hidden md:flex flex-1 justify-center min-w-0">
          <SearchBar variant="desktop" />
        </div>

        {/* Cụm phải: Khu vực thao tác cá nhân (Giao diện, Tài khoản, Giỏ hàng) */}
        <div className="flex items-center gap-1.5 sm:gap-2.5 shrink-0">
          <button
            type="button"
            onClick={toggleTheme}
            aria-label={
              theme === 'light'
                ? 'Chuyển sang giao diện tối'
                : 'Chuyển sang giao diện sáng'
            }
            title={
              theme === 'light'
                ? 'Chuyển sang giao diện tối'
                : 'Chuyển sang giao diện sáng'
            }
            className="w-10 h-10 rounded-xl border border-line bg-container hover:bg-hover flex items-center justify-center text-fg-muted hover:text-fg transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent-strong"
          >
            {theme === 'light' ? (
              <Moon className="w-4 h-4" />
            ) : (
              <Sun className="w-4 h-4 text-accent" />
            )}
          </button>

          <div className="hidden sm:block h-5 w-px bg-line" aria-hidden="true" />

          <NotificationBell />
          <AccountMenu />
          <CartButton />
        </div>
      </div>

      {/* Hàng Tìm kiếm riêng trên điện thoại giúp nhập liệu thoải mái, không tràn ngang */}
      <div className="md:hidden px-3 pb-2.5">
        <SearchBar variant="mobile" />
      </div>

      {/* Hàng 2 (Máy tính): Thanh Danh mục & Điều hướng + Drawer Menu trên Điện thoại */}
      <Navigation
        mobileMenuOpen={mobileMenuOpen}
        onCloseMobileMenu={() => setMobileMenuOpen(false)}
      />
    </header>
  );
};

export const CustomerHeader = Header;
