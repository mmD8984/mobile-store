import { apiClient } from './apiClient';
import { ApiResponse, User, UserAddress } from '@/types/models';

export interface ProfileBundle {
  profile: User;
  addresses: UserAddress[];
}

export interface UpdateProfilePayload {
  fullName: string;
  dateOfBirth?: string | null;
  avatarUrl?: string | null;
}

export interface UpsertAddressPayload {
  label?: string;
  recipientName: string;
  recipientPhone: string;
  province: string;
  district: string;
  ward: string;
  streetAddress: string;
  latitude?: number;
  longitude?: number;
  isDefault?: boolean;
}

export const profileService = {
  async getMyProfile(): Promise<ProfileBundle> {
    const res = await apiClient.get<ApiResponse<ProfileBundle>>('/profile');
    return res.data.data;
  },

  async updateMyProfile(payload: UpdateProfilePayload): Promise<User> {
    const res = await apiClient.put<ApiResponse<User>>('/profile', payload);
    return res.data.data;
  },

  async getAddresses(): Promise<UserAddress[]> {
    const res = await apiClient.get<ApiResponse<UserAddress[]>>('/profile/addresses');
    return res.data.data ?? [];
  },

  async addAddress(payload: UpsertAddressPayload): Promise<UserAddress> {
    const res = await apiClient.post<ApiResponse<UserAddress>>('/profile/addresses', payload);
    return res.data.data;
  },

  async updateAddress(addressId: number, payload: UpsertAddressPayload): Promise<UserAddress> {
    const res = await apiClient.put<ApiResponse<UserAddress>>(`/profile/addresses/${addressId}`, payload);
    return res.data.data;
  },

  async setDefaultAddress(addressId: number): Promise<UserAddress> {
    const res = await apiClient.patch<ApiResponse<UserAddress>>(`/profile/addresses/${addressId}/default`);
    return res.data.data;
  },

  async deleteAddress(addressId: number): Promise<void> {
    await apiClient.delete(`/profile/addresses/${addressId}`);
  },
};
