import React, { useState } from 'react';
import { APIProvider, Map, Marker } from '@vis.gl/react-google-maps';
import { motion } from 'framer-motion';
import {
  CheckCircle2,
  Clock,
  Compass,
  MapPin,
  Navigation,
  Phone,
  XCircle,
} from 'lucide-react';
import { StoreAvailabilityWithDistance } from '@/types/models';
import { buildGoogleMapsDirectionsUrl } from '@/utils/geoDistance';
import { formatDistanceKm, isStoreCurrentlyOpen } from '@/utils/formatters';

interface StoreMapLocatorProps {
  userLat: number;
  userLng: number;
  userLocationLabel: string;
  stores: StoreAvailabilityWithDistance[];
  selectedStoreId?: number | null;
  onSelectStore?: (store: StoreAvailabilityWithDistance) => void;
  productLabel?: string;
}

export const StoreMapLocator: React.FC<StoreMapLocatorProps> = ({
  userLat,
  userLng,
  userLocationLabel,
  stores,
  selectedStoreId,
  onSelectStore,
  productLabel,
}) => {
  const googleMapsApiKey = import.meta.env.VITE_GOOGLE_MAPS_API_KEY as
    | string
    | undefined;

  const nearestInStockStore = stores.find((s) => s.isInStockForRequestedQty);
  const [focusedStore, setFocusedStore] =
    useState<StoreAvailabilityWithDistance | null>(
      nearestInStockStore || stores[0] || null
    );

  const activeStore =
    stores.find((s) => s.id === selectedStoreId) ||
    focusedStore ||
    nearestInStockStore ||
    stores[0];

  const handleChooseStore = (store: StoreAvailabilityWithDistance) => {
    setFocusedStore(store);
    onSelectStore?.(store);
  };

  return (
    <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
      {/* Cột trái: Danh sách cửa hàng */}
      <div className="lg:col-span-5 flex flex-col gap-3">
        <div className="rounded-2xl border border-line bg-muted/50 p-3.5 space-y-1.5">
          <div className="flex items-center gap-2 font-semibold text-caption text-fg">
            <Compass className="w-4 h-4 text-accent-strong shrink-0" />
            <span>Khu vực đang xem: {userLocationLabel}</span>
          </div>

          {nearestInStockStore && (
            <div className="pt-2 border-t border-line flex items-start gap-2 text-fg bg-accent-tint border border-accent-strong/30 px-3 py-2 rounded-xl">
              <CheckCircle2 className="w-4 h-4 text-accent-strong shrink-0 mt-0.5" />
              <div className="text-caption">
                <span className="font-semibold">Gợi ý gần nhất: </span>
                <span>{nearestInStockStore.name}</span> cách bạn{' '}
                <strong className="mono text-accent-strong">
                  {formatDistanceKm(nearestInStockStore.distanceKm)}
                </strong>{' '}
                (còn <strong className="mono">{nearestInStockStore.availableQuantity}</strong> sản phẩm).
              </div>
            </div>
          )}
        </div>

        <div className="space-y-2 max-h-[430px] overflow-y-auto pr-1">
          {stores.map((store, idx) => {
            const isNearestAvailable =
              nearestInStockStore?.id === store.id &&
              store.isInStockForRequestedQty;
            const isSelected = activeStore?.id === store.id;

            return (
              <motion.div
                key={store.id}
                initial={{ opacity: 0, y: 8 }}
                animate={{ opacity: 1, y: 0 }}
                transition={{ delay: idx * 0.03, duration: 0.2 }}
                onClick={() => handleChooseStore(store)}
                className={`cursor-pointer rounded-2xl border p-3.5 transition-all ${
                  store.isInStockForRequestedQty ? 'rail-success' : 'rail-danger'
                } ${
                  isSelected
                    ? 'border-fg bg-container shadow-sm'
                    : 'border-line bg-container/75 hover:bg-container hover:border-line-strong'
                }`}
              >
                <div className="flex items-start justify-between gap-2">
                  <div className="min-w-0">
                    <div className="flex items-center gap-1.5 flex-wrap">
                      <span className="font-semibold text-fg text-meta truncate">
                        {store.name}
                      </span>
                      {isNearestAvailable && (
                        <span className="px-2 py-0.5 text-[10px] font-bold uppercase tracking-wide bg-accent text-on-accent rounded-md">
                          Gần nhất
                        </span>
                      )}
                    </div>
                    <p className="text-caption text-fg-muted mt-1 m-0">
                      {store.address}
                    </p>
                  </div>
                  <span className="mono shrink-0 px-2.5 py-1 rounded-xl bg-muted border border-line text-fg font-semibold text-caption">
                    {formatDistanceKm(store.distanceKm)}
                  </span>
                </div>

                <div className="mt-2.5 flex items-center justify-between flex-wrap gap-2 pt-2 border-t border-line text-caption">
                  {store.isInStockForRequestedQty ? (
                    <span className="inline-flex items-center gap-1.5 font-semibold text-success">
                      <CheckCircle2 className="w-3.5 h-3.5" />
                      <span>Còn {store.availableQuantity} sản phẩm</span>
                    </span>
                  ) : (
                    <span className="inline-flex items-center gap-1.5 font-semibold text-danger">
                      <XCircle className="w-3.5 h-3.5" />
                      <span>Tạm hết tại cửa hàng này</span>
                    </span>
                  )}

                  <a
                    href={buildGoogleMapsDirectionsUrl(
                      userLat,
                      userLng,
                      store.latitude,
                      store.longitude
                    )}
                    target="_blank"
                    rel="noreferrer"
                    onClick={(e) => e.stopPropagation()}
                    className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-primary text-on-primary hover:opacity-90 font-semibold text-[11px] no-underline transition-opacity"
                  >
                    <Navigation className="w-3 h-3" />
                    <span>Chỉ đường</span>
                  </a>
                </div>
              </motion.div>
            );
          })}
        </div>
      </div>

      {/* Cột phải: Bản đồ */}
      <div className="lg:col-span-7 flex flex-col rounded-2xl border border-line bg-container overflow-hidden min-h-[460px]">
        <div className="px-4 py-3 bg-muted border-b border-line flex items-center justify-between flex-wrap gap-2">
          <div className="flex items-center gap-2">
            <MapPin className="w-4 h-4 text-accent-strong" />
            <span className="text-meta font-semibold text-fg">
              Bản đồ cửa hàng{productLabel ? ` — ${productLabel}` : ''}
            </span>
          </div>
          {activeStore && (
            <span className="text-caption text-fg-muted">
              Đang xem: <strong className="text-fg">{activeStore.name}</strong>{' '}
              <span className="mono text-accent-strong font-semibold">
                ({formatDistanceKm(activeStore.distanceKm)})
              </span>
            </span>
          )}
        </div>

        <div className="relative flex-1 min-h-[360px] bg-muted">
          {googleMapsApiKey ? (
            <APIProvider apiKey={googleMapsApiKey}>
              <Map
                defaultZoom={13}
                center={{
                  lat: activeStore ? activeStore.latitude : userLat,
                  lng: activeStore ? activeStore.longitude : userLng,
                }}
                className="w-full h-full min-h-[360px]"
              >
                <Marker
                  position={{ lat: userLat, lng: userLng }}
                  title="Vị trí của bạn"
                />
                {stores.map((s) => (
                  <Marker
                    key={s.id}
                    position={{ lat: s.latitude, lng: s.longitude }}
                    title={`${s.name} - Còn: ${s.availableQuantity}`}
                    onClick={() => handleChooseStore(s)}
                  />
                ))}
              </Map>
            </APIProvider>
          ) : (
            <iframe
              title="Bản đồ cửa hàng MobileStore"
              className="w-full h-full min-h-[360px] border-0"
              loading="lazy"
              src={`https://maps.google.com/maps?q=${
                activeStore ? activeStore.latitude : userLat
              },${
                activeStore ? activeStore.longitude : userLng
              }&hl=vi&z=15&output=embed`}
            />
          )}
        </div>

        {activeStore && (
          <div className="p-3.5 bg-muted/60 border-t border-line flex items-center justify-between flex-wrap gap-3 text-caption">
            <div className="flex items-center gap-3">
              {activeStore.imageUrl && (
                <img
                  src={activeStore.imageUrl}
                  alt={activeStore.name}
                  className="w-14 h-14 rounded-xl object-cover border border-line shrink-0 hidden sm:block"
                />
              )}
              <div className="space-y-1">
                <div className="flex items-center gap-2 flex-wrap">
                  <span className="font-semibold text-fg text-meta">
                    {activeStore.name}
                  </span>
                  <span
                    className={`px-2 py-0.5 rounded-md text-[10.5px] font-bold ${
                      isStoreCurrentlyOpen(
                        activeStore.isActive,
                        activeStore.openTime,
                        activeStore.closeTime
                      )
                        ? 'bg-success-tint text-success'
                        : 'bg-warning-tint text-warning'
                    }`}
                  >
                    {isStoreCurrentlyOpen(
                      activeStore.isActive,
                      activeStore.openTime,
                      activeStore.closeTime
                    )
                      ? 'Đang mở cửa đón khách'
                      : 'Ngoài giờ mở cửa'}
                  </span>
                </div>
                <div className="flex items-center gap-4 text-fg-muted flex-wrap">
                  <span className="inline-flex items-center gap-1 mono">
                    <Phone className="w-3.5 h-3.5 text-fg-subtle" />
                    {activeStore.hotline}
                  </span>
                  <span className="inline-flex items-center gap-1 mono">
                    <Clock className="w-3.5 h-3.5 text-fg-subtle" />
                    {activeStore.openTime}–{activeStore.closeTime}
                  </span>
                </div>
              </div>
            </div>

            <a
              href={buildGoogleMapsDirectionsUrl(
                userLat,
                userLng,
                activeStore.latitude,
                activeStore.longitude
              )}
              target="_blank"
              rel="noreferrer"
              className="inline-flex items-center gap-1.5 h-9 px-3.5 rounded-xl bg-primary text-on-primary shadow-button hover:opacity-95 font-semibold text-caption no-underline transition-opacity"
            >
              <Navigation className="w-3.5 h-3.5" />
              <span>Xem đường đi</span>
            </a>
          </div>
        )}
      </div>
    </div>
  );
};
