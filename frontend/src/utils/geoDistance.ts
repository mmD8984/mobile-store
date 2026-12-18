/**
 * Công thức Haversine tính khoảng cách đường chim bay (km) giữa vị trí người dùng và tọa độ cửa hàng.
 * Đồng bộ 100% với hàm SQL fn_calculate_distance_km(lat1, lon1, lat2, lon2) trong PostgreSQL mobile_store_db.
 */
export function calculateHaversineDistanceKm(
  lat1: number,
  lon1: number,
  lat2: number,
  lon2: number
): number {
  const EARTH_RADIUS_KM = 6371.0;
  const toRad = (deg: number) => (deg * Math.PI) / 180.0;

  const dLat = toRad(lat2 - lat1);
  const dLon = toRad(lon2 - lon1);

  const a =
    Math.sin(dLat / 2) * Math.sin(dLat / 2) +
    Math.cos(toRad(lat1)) *
      Math.cos(toRad(lat2)) *
      Math.sin(dLon / 2) *
      Math.sin(dLon / 2);

  const c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
  return Number((EARTH_RADIUS_KM * c).toFixed(2));
}

/**
 * Tạo đường dẫn chỉ đường trực tiếp trên Google Maps từ vị trí hiện tại của người dùng đến cửa hàng
 */
export function buildGoogleMapsDirectionsUrl(
  userLat: number,
  userLng: number,
  storeLat: number,
  storeLng: number
): string {
  return `https://www.google.com/maps/dir/?api=1&origin=${userLat},${userLng}&destination=${storeLat},${storeLng}&travelmode=driving`;
}
