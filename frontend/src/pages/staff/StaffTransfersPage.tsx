import React from 'react';
import { useAuthStore } from '@/store/useAuthStore';
import { StockTransfersWorkspace } from '@/components/operations/StockTransfersWorkspace';

export const StaffTransfersPage: React.FC = () => {
  const user = useAuthStore((s) => s.user);
  return <StockTransfersWorkspace lockedStoreId={user?.storeId || 1} isAdminMode={false} />;
};
