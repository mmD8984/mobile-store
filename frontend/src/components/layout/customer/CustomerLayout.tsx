import React, { useEffect } from 'react';
import { Outlet } from 'react-router-dom';
import { useCatalogStore } from '@/store/useCatalogStore';
import { useAuthStore } from '@/store/useAuthStore';
import { ToastViewport } from '@/components/ui/ToastViewport';
import { CustomerHeader } from './CustomerHeader';
import { CustomerFooter } from './CustomerFooter';
import { CustomerMobileNav } from './CustomerMobileNav';

export const CustomerLayout: React.FC = () => {
  const fetchCatalog = useCatalogStore((s) => s.fetchCatalog);
  const { welcomePortalActive, dismissWelcomePortal } = useAuthStore();

  useEffect(() => {
    fetchCatalog();
  }, [fetchCatalog]);

  useEffect(() => {
    if (!welcomePortalActive) return;
    const timer = setTimeout(() => dismissWelcomePortal(), 900);
    return () => clearTimeout(timer);
  }, [welcomePortalActive, dismissWelcomePortal]);

  return (
    <div className="min-h-screen flex flex-col bg-layout text-fg">
      <ToastViewport />
      <CustomerHeader />
      <main className="flex-1 w-full max-w-7xl mx-auto px-4 sm:px-6 py-6">
        <Outlet />
      </main>
      <CustomerFooter />
      <CustomerMobileNav />
    </div>
  );
};
