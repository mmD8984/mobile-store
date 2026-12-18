import React from 'react';
import { MapPin, Navigation, Store } from 'lucide-react';
import { StoreAvailabilityWithDistance } from '@/types/models';
import { buildGoogleMapsDirectionsUrl } from '@/utils/geoDistance';
import { formatDistanceKm, isStoreCurrentlyOpen } from '@/utils/formatters';

interface ProductStoreAvailabilityCardProps {
  storesWithStock: StoreAvailabilityWithDistance[];
  nearestAvailableStore?: StoreAvailabilityWithDistance;
  latitude: number;
  longitude: number;
  locationLabel: string;
  isLocating: boolean;
  onDetectGps: () => void;
  onSelectStoreForOrder: (store: StoreAvailabilityWithDistance) => void;
  onSelectStoreForClickAndCollect?: (store: StoreAvailabilityWithDistance) => void;
}

export const ProductStoreAvailabilityCard: React.FC<
  ProductStoreAvailabilityCardProps
> = ({
  storesWithStock,
  nearestAvailableStore,
  latitude,
  longitude,
  locationLabel,
  isLocating,
  onDetectGps,
  onSelectStoreForOrder,
  onSelectStoreForClickAndCollect,
}) => {
  return (
    <div className="rounded-3xl border border-line bg-container p-5 space-y-3.5 shadow-sm">
      <div className="flex items-center justify-between gap-2 flex-wrap">
        <div className="flex items-center gap-2">
          <MapPin className="w-4 h-4 text-accent-strong" />
          <h2 className="m-0 text-subsection font-bold text-fg">
            Tình trạng còn hàng tại các cửa hàng
          </h2>
        </div>

        <button
          type="button"
          onClick={onDetectGps}
          disabled={isLocating}
          className="inline-flex items-center gap-1 px-2.5 py-1 rounded-xl border border-line bg-muted/60 hover:bg-hover text-[11.5px] font-semibold text-fg transition-colors cursor-pointer"
        >
          <Navigation
            className={`w-3 h-3 text-accent-strong ${
              isLocating ? 'animate-spin' : ''
            }`}
          />
          <span>{isLocating ? 'Đang định vị...' : 'Tìm gần vị trí của tôi'}</span>
        </button>
      </div>

      <div className="text-[12px] text-fg-muted">
        Khu vực đang xem: <strong className="text-fg">{locationLabel}</strong>
      </div>

      <div className="space-y-2 max-h-64 overflow-y-auto pr-1">
        {storesWithStock.map((st) => {
          const isNearest =
            nearestAvailableStore?.id === st.id && st.isInStockForRequestedQty;
          const isOpen = isStoreCurrentlyOpen(st.isActive, st.openTime, st.closeTime);
          return (
            <div
              key={st.id}
              className={`p-3 rounded-2xl border flex flex-col sm:flex-row sm:items-center justify-between gap-2.5 transition-colors ${
                st.isInStockForRequestedQty
                  ? isNearest
                    ? 'border-accent-strong bg-accent-tint/50'
                    : 'border-line bg-muted/30'
                  : 'border-line bg-muted/20 opacity-70'
              }`}
            >
              <div className="min-w-0 space-y-0.5">
                <div className="flex items-center gap-1.5 flex-wrap">
                  <span className="font-semibold text-caption text-fg">
                    {st.name}
                  </span>
                  <span className="mono text-[11px] px-2 py-0.5 rounded-md bg-container border border-line font-bold text-fg">
                    {formatDistanceKm(st.distanceKm)}
                  </span>
                  {isNearest && (
                    <span className="px-2 py-0.5 rounded-md bg-accent text-on-accent text-[10px] font-bold uppercase">
                      Gần bạn nhất
                    </span>
                  )}
                  <span
                    className={`px-1.5 py-0.5 rounded-md text-[10px] font-semibold ${
                      isOpen
                        ? 'bg-success-tint text-success'
                        : 'bg-muted text-fg-muted'
                    }`}
                  >
                    {isOpen ? 'Đang mở cửa' : `Mở cửa ${st.openTime}–${st.closeTime}`}
                  </span>
                </div>
                <div className="text-[11.5px] text-fg-muted truncate">
                  {st.address}
                </div>
                <div className="text-[11.5px]">
                  {st.isInStockForRequestedQty ? (
                    <span className="text-success font-semibold">
                      Còn {st.availableQuantity} sản phẩm khả dụng
                    </span>
                  ) : (
                    <span className="text-danger font-medium">
                      Tạm hết hàng tại cửa hàng này
                    </span>
                  )}
                </div>
              </div>

              <div className="flex flex-wrap items-center gap-1.5 shrink-0">
                {st.isInStockForRequestedQty &&
                  st.canClickAndCollect !== false &&
                  onSelectStoreForClickAndCollect && (
                    <button
                      type="button"
                      onClick={() => onSelectStoreForClickAndCollect(st)}
                      className="h-8 px-2.5 rounded-xl bg-accent-tint border border-accent-strong/40 text-fg text-[11.5px] font-semibold hover:bg-accent-tint/80 inline-flex items-center gap-1 cursor-pointer"
                    >
                      <Store className="w-3 h-3 text-accent-strong" />
                      <span>Giữ hàng nhận tại shop</span>
                    </button>
                  )}
                {st.isInStockForRequestedQty && (
                  <button
                    type="button"
                    onClick={() => onSelectStoreForOrder(st)}
                    className="h-8 px-3 rounded-xl bg-primary text-on-primary text-[11.5px] font-semibold hover:opacity-90 transition-opacity cursor-pointer"
                  >
                    Giao từ shop này
                  </button>
                )}
                <a
                  href={buildGoogleMapsDirectionsUrl(
                    latitude,
                    longitude,
                    st.latitude,
                    st.longitude
                  )}
                  target="_blank"
                  rel="noreferrer"
                  className="h-8 px-2.5 rounded-xl border border-line bg-container hover:bg-hover text-[11.5px] font-semibold text-fg flex items-center gap-1 no-underline"
                >
                  <Navigation className="w-3 h-3 text-accent-strong" />
                  <span>Chỉ đường</span>
                </a>
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );
};
