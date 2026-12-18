import { apiClient } from './apiClient';
import { ApiResponse } from '@/types/models';

export interface GeocodingResult {
  queryHash: string;
  formattedAddress: string;
  province: string;
  district: string;
  ward: string;
  latitude: number;
  longitude: number;
  provider: string;
  hitCount: number;
  fromCache: boolean;
}

export const geocodingService = {
  async reverseGeocode(lat: number, lng: number): Promise<GeocodingResult> {
    const res = await apiClient.get<ApiResponse<GeocodingResult>>('/geocoding/reverse', {
      params: { lat, lng },
    });
    return res.data.data;
  },

  async forwardGeocode(address: string): Promise<GeocodingResult> {
    const res = await apiClient.get<ApiResponse<GeocodingResult>>('/geocoding/forward', {
      params: { address },
    });
    return res.data.data;
  },
};
