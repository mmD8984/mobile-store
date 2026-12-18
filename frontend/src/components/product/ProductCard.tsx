import React, { useMemo, useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { motion } from 'framer-motion';
import {
  CheckCircle2,
  ChevronRight,
  ImageOff,
  Layers,
  MapPin,
  ShieldCheck,
  ShoppingCart,
  Star,
  XCircle,
} from 'lucide-react';
import { Product } from '@/types/models';
import { useCatalogStore } from '@/store/useCatalogStore';
import { useCartStore } from '@/store/useCartStore';
import { useAuthStore } from '@/store/useAuthStore';
import { useLocationStore } from '@/store/useLocationStore';
import { useUiStore } from '@/store/useUiStore';
import { getApiErrorMessage } from '@/services/apiClient';
import { ConcentricRipple } from '@/components/ui/ConcentricRipple';
import { calculateHaversineDistanceKm } from '@/utils/geoDistance';
import {
  formatCurrencyVnd,
  formatDistanceKm,
  getProductTypeLabel,
} from '@/utils/formatters';
import {
  extractSelectableDimensions,
  getSkuColor,
  sameAttrValue,
} from '@/utils/variantAttributes';

interface ProductCardProps {
  product: Product;
}

export const ProductCard: React.FC<ProductCardProps> = ({ product }) => {
  const navigate = useNavigate();
  const location = useLocation();
  const addItem = useCartStore((s) => s.addItem);
  const user = useAuthStore((s) => s.user);
  const { latitude, longitude } = useLocationStore();
  const showToast = useUiStore((s) => s.showToast);
  const inventories = useCatalogStore((s) => s.inventories);
  const stores = useCatalogStore((s) => s.stores);

  const activeSkus = useMemo(
    () => product.skus.filter((s) => s.isActive !== false),
    [product.skus]
  );

  const [previewColor, setPreviewColor] = useState<string | null>(null);
  const [imgBroken, setImgBroken] = useState(false);

  const isMultiVariant = activeSkus.length > 1;
  const singleSku = activeSkus.length === 1 ? activeSkus[0] : null;
  const hasPriceRange = product.maxPrice > product.minPrice;

  const dimensions = useMemo(
    () => extractSelectableDimensions(activeSkus),
    [activeSkus]
  );
  const colorDimension = dimensions.find((d) => d.canonicalKey === 'color');
  const secondaryDimension = dimensions.find((d) => d.canonicalKey !== 'color');

  // Resolve primary or previewed-color image
  const displayImageUrl = useMemo(() => {
    if (previewColor) {
      const colorImg = product.images?.find(
        (im) => sameAttrValue(im.colorLabel, previewColor) && im.imageUrl
      );
      if (colorImg?.imageUrl) return colorImg.imageUrl;
      const colorSku = activeSkus.find(
        (s) => sameAttrValue(getSkuColor(s), previewColor) && s.thumbnailUrl
      );
      if (colorSku?.thumbnailUrl) return colorSku.thumbnailUrl;
    }
    const primaryGallery = product.images?.find((im) => im.isPrimary && im.imageUrl);
    return (
      product.thumbnailUrl ||
      primaryGallery?.imageUrl ||
      product.images?.[0]?.imageUrl ||
      singleSku?.thumbnailUrl ||
      ''
    );
  }, [previewColor, product.images, product.thumbnailUrl, activeSkus, singleSku]);

  // Representative discount badge from lowest-priced SKU
  const representativeSku = activeSkus[0];
  const hasDiscount = representativeSku
    ? representativeSku.listPrice > representativeSku.salePrice
    : false;
  const discountPercent =
    hasDiscount && representativeSku
      ? Math.round(
          ((representativeSku.listPrice - representativeSku.salePrice) /
            representativeSku.listPrice) *
            100
        )
      : 0;

  // Parent-product stock summary across all active child SKUs
  const stockSummary = useMemo(() => {
    const skuIds = new Set(activeSkus.map((s) => s.id));
    if (skuIds.size === 0) {
      return {
        totalAvailable: 0,
        storesInStockCount: 0,
        nearestDistanceKm: null as number | null,
      };
    }

    const matchingInv = inventories.filter(
      (inv) => skuIds.has(inv.skuId) && inv.availableQuantity > 0
    );

    if (matchingInv.length === 0) {
      const fallbackAvail =
        product.totalAvailableStock ??
        activeSkus.reduce((sum, s) => sum + (s.availableQuantity ?? 0), 0);
      return {
        totalAvailable: fallbackAvail,
        storesInStockCount: fallbackAvail > 0 ? 1 : 0,
        nearestDistanceKm: null as number | null,
      };
    }

    const totalAvailable = matchingInv.reduce(
      (sum, inv) => sum + inv.availableQuantity,
      0
    );

    const uniqueStoreIds = Array.from(new Set(matchingInv.map((i) => i.storeId)));
    const storesWithDistance = uniqueStoreIds
      .map((stId) => {
        const store = stores.find((s) => s.id === stId && s.isActive);
        if (!store) return null;
        return {
          store,
          distanceKm: calculateHaversineDistanceKm(
            latitude,
            longitude,
            store.latitude,
            store.longitude
          ),
        };
      })
      .filter((item): item is NonNullable<typeof item> => item !== null)
      .sort((a, b) => a.distanceKm - b.distanceKm);

    const nearest = storesWithDistance[0];

    return {
      totalAvailable,
      storesInStockCount: storesWithDistance.length,
      nearestDistanceKm: nearest ? nearest.distanceKm : null,
    };
  }, [activeSkus, inventories, stores, latitude, longitude, product.totalAvailableStock]);

  const specChips = useMemo(() => {
    const entries = Object.entries(product.specifications || {});
    return entries.slice(0, 2).map(([key, value]) => ({
      key,
      value:
        typeof value === 'boolean' ? (value ? 'Có' : 'Không') : String(value),
    }));
  }, [product.specifications]);

  const checkCustomerAccess = (redirectPath: string): boolean => {
    if (!user) {
      showToast('Vui lòng đăng nhập để thêm sản phẩm vào giỏ hàng.', 'info');
      navigate('/login', { state: { from: redirectPath } });
      return false;
    }
    if (user.role !== 'CUSTOMER') {
      showToast(
        'Tài khoản quản lý không dùng giỏ hàng mua lẻ. Vui lòng dùng tài khoản khách hàng.',
        'info'
      );
      return false;
    }
    return true;
  };

  const handleSingleSkuAddToCart = async (e: React.MouseEvent, buyNow = false) => {
    e.preventDefault();
    e.stopPropagation();
    if (!singleSku) return;
    if (
      !checkCustomerAccess(
        buyNow ? `/products/${product.slug}` : `${location.pathname}${location.search}`
      )
    ) {
      return;
    }

    try {
      await addItem(
        {
          skuId: singleSku.id,
          productId: product.id,
          productName: product.name,
          skuName: singleSku.name,
          skuCode: singleSku.skuCode,
          variantAttributes: singleSku.variantAttributes,
          productType: product.productType,
          requiresSerial: product.requiresSerial,
          unitPrice: singleSku.salePrice,
          listPrice: singleSku.listPrice,
          quantity: 1,
          thumbnailUrl: singleSku.thumbnailUrl || product.thumbnailUrl,
        },
        1
      );
      if (buyNow) {
        navigate('/cart');
      } else {
        showToast(
          `Đã thêm "${product.name} (${singleSku.name})" vào giỏ hàng.`,
          'success'
        );
      }
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể thêm vào giỏ hàng.'), 'warning');
    }
  };

  return (
    <motion.div
      whileHover={{ y: -4 }}
      transition={{ duration: 0.2, ease: [0.16, 1, 0.3, 1] }}
      className="group rounded-2xl border border-line bg-container hover:border-fg/30 hover:shadow-pop transition-colors duration-200 flex flex-col overflow-hidden h-full"
    >
      <Link
        to={`/products/${product.slug}`}
        className="relative aspect-[4/3] bg-muted/40 p-4 flex items-center justify-center overflow-hidden border-b border-line"
      >
        <ConcentricRipple
          size="md"
          tone="accent"
          className="opacity-0 group-hover:opacity-100 transition-opacity duration-300"
        />

        {displayImageUrl && !imgBroken ? (
          <img
            src={displayImageUrl}
            alt={product.name}
            loading="lazy"
            onError={() => setImgBroken(true)}
            className="relative z-10 max-h-full max-w-full object-contain group-hover:scale-105 transition-transform duration-300 rounded-xl"
          />
        ) : (
          <div className="relative z-10 flex flex-col items-center justify-center gap-1.5 text-fg-subtle text-center p-2">
            <ImageOff className="w-7 h-7" />
            <span className="text-[11px] font-medium">Đang cập nhật ảnh</span>
          </div>
        )}

        <div className="absolute top-2.5 left-2.5 flex flex-wrap items-center gap-1.5 z-20">
          {product.flashSaleMinPrice && product.flashSaleMinPrice < product.minPrice && (
            <span className="px-2 py-0.5 rounded-lg bg-warning text-fg text-[11px] font-extrabold tracking-tight shadow-sm">
              ⚡ Giờ vàng
            </span>
          )}
          {hasDiscount && discountPercent > 0 && (
            <span className="px-2 py-0.5 rounded-lg bg-danger text-white text-[11px] font-bold tracking-tight shadow-sm">
              -{discountPercent}%
            </span>
          )}
          <span className="px-2 py-0.5 rounded-lg bg-container/95 backdrop-blur border border-line text-[11px] font-semibold text-fg">
            {getProductTypeLabel(product.productType)}
          </span>
        </div>

        {product.warrantyMonths > 0 && (
          <div className="absolute top-2.5 right-2.5 z-20">
            <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-lg bg-container/95 backdrop-blur border border-line text-[11px] font-medium text-fg-muted">
              <ShieldCheck className="w-3 h-3 text-accent-strong" />
              BH {product.warrantyMonths}T
            </span>
          </div>
        )}
      </Link>

      <div className="p-4 flex-1 flex flex-col justify-between gap-3">
        <div className="space-y-2">
          <div className="flex items-center justify-between gap-2 text-[11.5px]">
            <span className="font-semibold uppercase tracking-wider text-fg-muted px-2 py-0.5 rounded-md bg-muted border border-line">
              {product.brandName}
            </span>

            {product.ratingCount > 0 && (
              <span className="inline-flex items-center gap-1 text-fg-muted">
                <Star className="w-3.5 h-3.5 text-warning fill-warning" />
                <strong className="mono text-fg font-semibold">
                  {product.ratingAvg}
                </strong>
                <span className="text-fg-subtle">({product.ratingCount})</span>
              </span>
            )}
          </div>

          <Link
            to={`/products/${product.slug}`}
            className="block text-[15px] font-semibold leading-snug text-fg group-hover:text-link transition-colors line-clamp-2 min-h-[2.6rem] no-underline"
            title={product.name}
          >
            {product.name}
          </Link>

          {/* Variant Option Preview Tags on Parent Product Card */}
          {secondaryDimension && secondaryDimension.values.length > 0 && (
            <div className="flex flex-wrap gap-1 pt-0.5">
              {secondaryDimension.values.slice(0, 4).map((val) => (
                <span
                  key={val}
                  className="px-2 py-0.5 rounded-md text-[11px] font-semibold border border-line bg-muted/60 text-fg"
                >
                  {val}
                </span>
              ))}
            </div>
          )}

          {colorDimension && colorDimension.values.length > 1 && (
            <div className="flex flex-wrap items-center gap-1 pt-0.5">
              <span className="text-[11px] text-fg-subtle mr-0.5">Màu:</span>
              {colorDimension.values.slice(0, 4).map((colorVal) => {
                const isPreview = sameAttrValue(previewColor, colorVal);
                return (
                  <button
                    key={colorVal}
                    type="button"
                    onClick={(e) => {
                      e.preventDefault();
                      setImgBroken(false);
                      setPreviewColor((prev) =>
                        sameAttrValue(prev, colorVal) ? null : colorVal
                      );
                    }}
                    className={`px-1.5 py-0.5 rounded-md text-[10.5px] font-medium border transition-colors cursor-pointer ${
                      isPreview
                        ? 'border-fg bg-accent-tint text-fg font-semibold'
                        : 'border-line bg-container text-fg-muted hover:text-fg'
                    }`}
                  >
                    {colorVal}
                  </button>
                );
              })}
              {colorDimension.values.length > 4 && (
                <span className="text-[10.5px] text-fg-subtle">
                  +{colorDimension.values.length - 4}
                </span>
              )}
            </div>
          )}

          {!isMultiVariant && singleSku && !secondaryDimension && (
            <div className="text-[11.5px] text-fg-muted truncate">
              Phiên bản: <strong className="text-fg">{singleSku.name}</strong>
            </div>
          )}

          {specChips.length > 0 && (
            <div className="flex flex-wrap gap-1 pt-0.5">
              {specChips.map((chip) => (
                <span
                  key={chip.key}
                  className="text-[11px] bg-muted/80 text-fg-muted px-2 py-0.5 rounded-md border border-line truncate max-w-[145px]"
                  title={`${chip.key}: ${chip.value}`}
                >
                  {chip.value}
                </span>
              ))}
            </div>
          )}
        </div>

        <div className="pt-3 border-t border-line space-y-2.5">
          <div>
            {product.flashSaleMinPrice && product.flashSaleMinPrice < product.minPrice ? (
              <div>
                <div className="text-[11px] font-bold text-danger">
                  Giá ưu đãi Giờ vàng
                </div>
                <div className="flex items-baseline gap-2 flex-wrap">
                  <span className="text-[19px] font-extrabold mono text-danger tracking-tight">
                    {formatCurrencyVnd(product.flashSaleMinPrice)}
                  </span>
                  <span className="text-[12px] mono text-fg-subtle line-through">
                    {formatCurrencyVnd(product.minPrice)}
                  </span>
                </div>
              </div>
            ) : hasPriceRange ? (
              <div>
                <div className="text-[11px] font-medium text-fg-muted">
                  Giá từ ({activeSkus.length} phiên bản)
                </div>
                <div className="flex items-baseline gap-1.5 flex-wrap">
                  <span className="text-[18.5px] font-bold mono text-danger tracking-tight">
                    {formatCurrencyVnd(product.minPrice)}
                  </span>
                  <span className="text-[11.5px] mono text-fg-subtle">
                    – {formatCurrencyVnd(product.maxPrice)}
                  </span>
                </div>
              </div>
            ) : (
              <div>
                <div className="flex items-baseline gap-2 flex-wrap">
                  <span className="text-[19px] font-bold mono text-danger tracking-tight">
                    {formatCurrencyVnd(
                      singleSku ? singleSku.salePrice : product.minPrice
                    )}
                  </span>
                  {singleSku && singleSku.listPrice > singleSku.salePrice && (
                    <span className="text-[12px] mono text-fg-subtle line-through">
                      {formatCurrencyVnd(singleSku.listPrice)}
                    </span>
                  )}
                </div>
              </div>
            )}
          </div>

          <Link
            to={`/products/${product.slug}`}
            className={`flex items-center justify-between gap-1.5 px-2.5 py-1.5 rounded-xl border text-[11.5px] no-underline transition-colors ${
              stockSummary.totalAvailable > 0
                ? 'bg-accent-tint/60 border-accent-strong/30 text-fg hover:bg-accent-tint'
                : 'bg-danger-tint/50 border-danger/20 text-danger'
            }`}
          >
            {stockSummary.totalAvailable > 0 ? (
              <>
                <span className="inline-flex items-center gap-1 font-medium truncate">
                  <CheckCircle2 className="w-3.5 h-3.5 text-accent-strong shrink-0" />
                  <span className="truncate">
                    Còn tại <strong>{stockSummary.storesInStockCount} cửa hàng</strong>
                  </span>
                </span>
                {stockSummary.nearestDistanceKm !== null && (
                  <span className="mono text-[11px] font-bold text-accent-strong shrink-0 flex items-center gap-0.5">
                    <MapPin className="w-3 h-3" />
                    {formatDistanceKm(stockSummary.nearestDistanceKm)}
                  </span>
                )}
              </>
            ) : (
              <span className="inline-flex items-center gap-1 font-medium">
                <XCircle className="w-3.5 h-3.5 shrink-0" />
                <span>Tạm hết hàng</span>
              </span>
            )}
          </Link>

          {isMultiVariant ? (
            <Link
              to={`/products/${product.slug}`}
              className="w-full h-9 px-3 rounded-xl bg-primary text-on-primary text-caption font-semibold shadow-button hover:opacity-95 transition-opacity flex items-center justify-center gap-1.5 no-underline"
            >
              <Layers className="w-3.5 h-3.5" />
              <span>Chọn phiên bản</span>
              <ChevronRight className="w-3.5 h-3.5" />
            </Link>
          ) : (
            <div className="grid grid-cols-5 gap-1.5">
              <motion.button
                whileTap={{ scale: 0.96 }}
                type="button"
                onClick={(e) => handleSingleSkuAddToCart(e, true)}
                disabled={stockSummary.totalAvailable === 0 || !singleSku}
                className="col-span-3 h-9 px-3 rounded-xl bg-primary text-on-primary text-caption font-semibold shadow-button hover:opacity-95 disabled:opacity-40 disabled:cursor-not-allowed transition-opacity flex items-center justify-center cursor-pointer"
              >
                Mua ngay
              </motion.button>
              <motion.button
                whileTap={{ scale: 0.96 }}
                type="button"
                onClick={(e) => handleSingleSkuAddToCart(e, false)}
                disabled={stockSummary.totalAvailable === 0 || !singleSku}
                title="Thêm vào giỏ hàng"
                className="col-span-2 h-9 px-2.5 rounded-xl border border-line bg-muted/70 hover:bg-hover text-fg text-caption font-semibold disabled:opacity-40 disabled:cursor-not-allowed transition-colors flex items-center justify-center gap-1 cursor-pointer"
              >
                <ShoppingCart className="w-3.5 h-3.5" />
                <span>Thêm</span>
              </motion.button>
            </div>
          )}
        </div>
      </div>
    </motion.div>
  );
};
