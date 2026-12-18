import React from 'react';
import { StockTransfersWorkspace } from '@/components/operations/StockTransfersWorkspace';

export const AdminTransfersPage: React.FC = () => {
  return <StockTransfersWorkspace isAdminMode={true} />;
};
