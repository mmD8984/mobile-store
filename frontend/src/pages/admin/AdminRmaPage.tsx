import React from 'react';
import { RmaWorkspace } from '@/components/operations/RmaWorkspace';

export const AdminRmaPage: React.FC = () => {
  return <RmaWorkspace isAdminMode={true} />;
};
