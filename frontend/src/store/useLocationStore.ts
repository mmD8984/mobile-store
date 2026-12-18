import { create } from 'zustand';
import { geocodingService } from '@/services/geocodingService';

export interface PresetLocation {
  label: string;
  latitude: number;
  longitude: number;
}

export const PRESET_LOCATIONS: PresetLocation[] = [
  {
    label: 'Khu Công Nghệ Cao (TP. Thủ Đức, TP.HCM)',
    latitude: 10.8712,
    longitude: 106.7918,
  },
  {
    label: 'Vincom Thủ Đức (216 Võ Văn Ngân, TP. Thủ Đức)',
    latitude: 10.8505,
    longitude: 106.7652,
  },
  {
    label: 'Phố đi bộ Nguyễn Huệ (Quận 1, TP.HCM)',
    latitude: 10.7744,
    longitude: 106.7035,
  },
  {
    label: 'Crescent Mall (Phú Mỹ Hưng, Quận 7, TP.HCM)',
    latitude: 10.7289,
    longitude: 106.7186,
  },
];

interface LocationState {
  latitude: number;
  longitude: number;
  locationLabel: string;
  isLocating: boolean;
  error: string | null;
  setCoordinates: (lat: number, lng: number, label?: string) => void;
  detectBrowserGps: () => void;
}

export const useLocationStore = create<LocationState>((set) => ({
  latitude: PRESET_LOCATIONS[0].latitude,
  longitude: PRESET_LOCATIONS[0].longitude,
  locationLabel: PRESET_LOCATIONS[0].label,
  isLocating: false,
  error: null,

  setCoordinates: (latitude, longitude, label) => {
    set({
      latitude,
      longitude,
      locationLabel:
        label || `Tọa độ GPS (${latitude.toFixed(4)}, ${longitude.toFixed(4)})`,
      error: null,
    });
    // CN 44: Tra cứu & lưu bộ đệm geocoding_cache trên PostgreSQL khi chưa có nhãn cụ thể
    if (!label) {
      geocodingService
        .reverseGeocode(latitude, longitude)
        .then((geo) => {
          if (geo?.formattedAddress) {
            set({ locationLabel: geo.formattedAddress });
          }
        })
        .catch(() => undefined);
    }
  },

  detectBrowserGps: () => {
    if (!navigator.geolocation) {
      set({ error: 'Trình duyệt của bạn không hỗ trợ định vị vị trí.' });
      return;
    }
    set({ isLocating: true, error: null });
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        const lat = Number(pos.coords.latitude.toFixed(5));
        const lng = Number(pos.coords.longitude.toFixed(5));
        set({
          latitude: lat,
          longitude: lng,
          locationLabel: `Vị trí GPS thực tế (${lat.toFixed(4)}, ${lng.toFixed(4)})`,
          isLocating: false,
          error: null,
        });
        geocodingService
          .reverseGeocode(lat, lng)
          .then((geo) => {
            if (geo?.formattedAddress) {
              set({ locationLabel: geo.formattedAddress });
            }
          })
          .catch(() => undefined);
      },
      (err) => {
        set({
          isLocating: false,
          error: `Không lấy được GPS trình duyệt (${err.message}). Đang dùng vị trí mặc định.`,
        });
      },
      { enableHighAccuracy: true, timeout: 8000 }
    );
  },
}));
