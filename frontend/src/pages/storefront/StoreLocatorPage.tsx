import React, { useEffect, useState } from 'react';
import { motion } from 'framer-motion';
import { Building2, CheckCircle2, Compass, PackageSearch } from 'lucide-react';
import { Product, StoreAvailabilityWithDistance } from '@/types/models';
import { productService } from '@/services/productService';
import { storeLocatorService } from '@/services/storeLocatorService';
import { useLocationStore } from '@/store/useLocationStore';
import { useCatalogStore } from '@/store/useCatalogStore';
import { StoreMapLocator } from '@/components/map/StoreMapLocator';
import { formatDistanceKm } from '@/utils/formatters';

export const StoreLocatorPage: React.FC = () => {
  const { latitude, longitude, locationLabel } = useLocationStore();
  const catalogProducts = useCatalogStore((s) => s.products);
  const [products, setProducts] = useState<Product[]>(catalogProducts);
  const [selectedSkuId, setSelectedSkuId] = useState<number | undefined>(
    undefined
  );
  const [stores, setStores] = useState<StoreAvailabilityWithDistance[]>([]);

  useEffect(() => {
    if (catalogProducts.length > 0) {
      setProducts(catalogProducts);
    } else {
      productService
        .getProducts()
        .then(setProducts)
        .catch(() => setProducts([]));
    }
  }, [catalogProducts]);

  useEffect(() => {
    storeLocatorService
      .findStoresWithStockBySku(latitude, longitude, selectedSkuId, 1)
      .then(setStores);
  }, [latitude, longitude, selectedSkuId]);

  const allSkus = products.flatMap((p) =>
    p.skus.map((sku) => ({
      skuId: sku.id,
      label: `${p.name} — ${sku.name}`,
    }))
  );

  const selectedSkuLabel = allSkus.find((s) => s.skuId === selectedSkuId)?.label;
  const inStockCount = stores.filter((s) => s.isInStockForRequestedQty).length;
  const nearestInStock = stores.find((s) => s.isInStockForRequestedQty);

  return (
    <motion.div
      initial={{ opacity: 0, y: 8 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ duration: 0.22 }}
      className="space-y-5"
    >
      <div>
        <h1 className="m-0 text-title font-bold text-fg">
          Hệ thống cửa hàng MobileStore
        </h1>
        <p className="m-0 mt-1 text-caption text-fg-muted">
          Tìm cửa hàng gần vị trí của bạn nhất và kiểm tra nhanh sản phẩm còn sẵn tại quầy.
        </p>
      </div>

      {/* Summary Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
        <div className="rounded-2xl border border-line bg-container p-4 flex items-center justify-between">
          <div>
            <div className="text-caption text-fg-muted">Cửa hàng còn sẵn hàng</div>
            <div className="mt-1 text-kpi mono text-fg">
              {inStockCount}/{stores.length} cửa hàng
            </div>
          </div>
          <div className="w-10 h-10 rounded-xl bg-success-tint text-success flex items-center justify-center">
            <CheckCircle2 className="w-5 h-5" />
          </div>
        </div>

        <div className="rounded-2xl border border-line bg-container p-4 flex items-center justify-between">
          <div className="min-w-0">
            <div className="text-caption text-fg-muted">Cửa hàng gần bạn nhất</div>
            <div className="mt-1 text-section font-bold text-fg truncate">
              {nearestInStock ? nearestInStock.name : 'Đang xác định...'}
            </div>
          </div>
          <div className="w-10 h-10 rounded-xl bg-accent-tint text-accent-strong flex items-center justify-center shrink-0">
            <Building2 className="w-5 h-5" />
          </div>
        </div>

        <div className="rounded-2xl border border-line bg-container p-4 flex items-center justify-between">
          <div>
            <div className="text-caption text-fg-muted">Khoảng cách ước tính</div>
            <div className="mt-1 text-kpi mono text-accent-strong">
              {nearestInStock ? formatDistanceKm(nearestInStock.distanceKm) : '—'}
            </div>
          </div>
          <div className="w-10 h-10 rounded-xl bg-info-tint text-info flex items-center justify-center">
            <Compass className="w-5 h-5" />
          </div>
        </div>
      </div>

      {/* Product Filter */}
      <div className="rounded-2xl border border-line bg-container p-4 flex flex-col sm:flex-row sm:items-center gap-3">
        <div className="inline-flex items-center gap-2 text-caption font-semibold text-fg shrink-0">
          <PackageSearch className="w-4 h-4 text-accent-strong" />
          <span>Kiểm tra tồn kho theo sản phẩm:</span>
        </div>
        <select
          aria-label="Chọn sản phẩm cần tìm cửa hàng còn hàng"
          value={selectedSkuId ?? ''}
          onChange={(e) =>
            setSelectedSkuId(e.target.value ? Number(e.target.value) : undefined)
          }
          className="flex-1 h-10 px-3.5 rounded-xl border border-line bg-muted/50 focus:bg-container focus:border-fg text-caption font-medium text-fg outline-none cursor-pointer"
        >
          <option value="">Tất cả sản phẩm tại hệ thống cửa hàng</option>
          {allSkus.map((item) => (
            <option key={item.skuId} value={item.skuId}>
              {item.label}
            </option>
          ))}
        </select>
      </div>

      <div className="rounded-3xl border border-line bg-container p-4 sm:p-5">
        <StoreMapLocator
          userLat={latitude}
          userLng={longitude}
          userLocationLabel={locationLabel}
          stores={stores}
          productLabel={selectedSkuLabel}
        />
      </div>
    </motion.div>
  );
};
