import React from 'react';
import { Link, useLocation } from 'react-router-dom';
import { Briefcase, ShoppingBag } from 'lucide-react';
import { useAuthStore } from '@/store/useAuthStore';
import { useCartStore } from '@/store/useCartStore';
import { getDefaultHomeByRole } from '@/utils/navigation';

export const CartButton: React.FC = () => {
  const location = useLocation();
  const user = useAuthStore((s) => s.user);
  const totalCartItems = useCartStore((s) => s.getTotalItemsCount());

  const isCustomerOrGuest = !user || user.role === 'CUSTOMER';
  const isCartActive = location.pathname.startsWith('/cart');

  if (!isCustomerOrGuest) {
    return (
      <Link
        to={getDefaultHomeByRole(user?.role)}
        className="inline-flex items-center gap-2 h-10 px-3.5 rounded-xl bg-primary hover:bg-primary-hover text-on-primary text-caption font-semibold no-underline shadow-button transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent-strong"
      >
        <Briefcase className="w-4 h-4 text-accent shrink-0" />
        <span className="hidden sm:inline">Khu vực làm việc</span>
      </Link>
    );
  }

  return (
    <Link
      to="/cart"
      aria-label={`Giỏ hàng (${totalCartItems} sản phẩm)`}
      className={`relative inline-flex items-center gap-2 h-10 px-3 sm:px-3.5 rounded-xl border text-caption font-semibold no-underline transition-all focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent-strong ${
        isCartActive
          ? 'bg-primary text-on-primary border-primary shadow-button'
          : 'bg-primary text-on-primary border-primary hover:bg-primary-hover shadow-sm'
      }`}
    >
      <div className="relative flex items-center">
        <ShoppingBag className="w-4 h-4 text-accent shrink-0" />
      </div>
      <span className="hidden md:inline">Giỏ hàng</span>
      <span
        className={`min-w-[22px] h-5 px-1.5 rounded-full text-[11px] font-bold flex items-center justify-center mono ${
          totalCartItems > 0
            ? 'bg-accent text-on-accent'
            : 'bg-white/15 text-on-primary'
        }`}
      >
        {totalCartItems}
      </span>
    </Link>
  );
};
