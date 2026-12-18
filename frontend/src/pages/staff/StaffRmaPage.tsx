import React from 'react';
import { useAuthStore } from '@/store/useAuthStore';
import { RmaWorkspace } from '@/components/operations/RmaWorkspace';

export const StaffRmaPage: React.FC = () => {
  const user = useAuthStore((s) => s.user);
  return <RmaWorkspace lockedStoreId={user?.storeId || 1} isAdminMode={false} />;
};
