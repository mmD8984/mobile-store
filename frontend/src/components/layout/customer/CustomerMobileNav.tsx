import React from 'react';
import { Link, useLocation } from 'react-router-dom';
import { Home, ShieldCheck, ShoppingBag, Store, User } from 'lucide-react';
import { useAuthStore } from '@/store/useAuthStore';
import { useCartStore } from '@/store/useCartStore';

export const CustomerMobileNav: React.FC = () => {
  const location = useLocation();
  const user = useAuthStore((s) => s.user);
  const totalCartItems = useCartStore((s) => s.getTotalItemsCount());

  const items = [
    {
      to: '/',
      label: 'Mua sắm',
      icon: Home,
      active: location.pathname === '/',
    },
    {
      to: '/stores',
      label: 'Cửa hàng',
      icon: Store,
      active: location.pathname.startsWith('/stores'),
    },
    {
      to: '/cart',
      label: 'Giỏ hàng',
      icon: ShoppingBag,
      badge: totalCartItems,
      active: location.pathname.startsWith('/cart'),
    },
    {
      to: '/warranty',
      label: 'Bảo hành',
      icon: ShieldCheck,
      active: location.pathname.startsWith('/warranty'),
    },
    {
      to: user ? (user.role === 'CUSTOMER' ? '/account' : '/login') : '/login',
      label: 'Tài khoản',
      icon: User,
      active:
        location.pathname.startsWith('/account') ||
        location.pathname.startsWith('/orders') ||
        location.pathname.startsWith('/login'),
    },
  ];

  return (
    <nav className="md:hidden fixed bottom-0 inset-x-0 z-40 bg-container/95 backdrop-blur-md border-t border-line px-2 py-1.5">
      <div className="grid grid-cols-5 gap-1">
        {items.map((item) => {
          const Icon = item.icon;
          return (
            <Link
              key={item.label}
              to={item.to}
              className={`relative flex flex-col items-center justify-center py-1 rounded-xl no-underline transition-colors ${
                item.active
                  ? 'text-accent-strong font-bold'
                  : 'text-fg-muted hover:text-fg font-medium'
              }`}
            >
              <div className="relative">
                <Icon className="w-5 h-5" />
                {item.badge && item.badge > 0 ? (
                  <span className="absolute -top-1.5 -right-2.5 min-w-[16px] h-4 px-1 rounded-full bg-accent text-on-accent text-[10px] font-bold flex items-center justify-center mono">
                    {item.badge}
                  </span>
                ) : null}
              </div>
              <span className="text-[10.5px] mt-0.5">{item.label}</span>
            </Link>
          );
        })}
      </div>
    </nav>
  );
};
