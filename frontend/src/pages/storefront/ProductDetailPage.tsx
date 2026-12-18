import React, { useEffect, useMemo, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { motion } from 'framer-motion';
import {
  AlertTriangle,
  ArrowLeft,
  CheckCircle2,
  ChevronRight,
  Minus,
  Plus,
  ShoppingCart,
  Smartphone,
  Sparkles,
  Star,
  Store,
  Truck,
  XCircle,
  Zap,
} from 'lucide-react';
import {
  Product,
  ProductSku,
  StoreAvailabilityWithDistance,
} from '@/types/models';
import { productService } from '@/services/productService';
import { storeLocatorService } from '@/services/storeLocatorService';
import { getApiErrorMessage } from '@/services/apiClient';
import { useLocationStore } from '@/store/useLocationStore';
import { useCartStore } from '@/store/useCartStore';
import { useAuthStore } from '@/store/useAuthStore';
import { useUiStore } from '@/store/useUiStore';
import { useCatalogStore } from '@/store/useCatalogStore';
import { StoreMapLocator } from '@/components/map/StoreMapLocator';
import { ProductCard } from '@/components/product/ProductCard';
import { ProductDescriptionArticle } from '@/components/product/ProductDescriptionArticle';
import { ProductGalleryAndSpecs } from '@/components/product/ProductGalleryAndSpecs';
import { ProductHighlightsBox } from '@/components/product/ProductHighlightsBox';
import { ProductSpecificationsTable } from '@/components/product/ProductSpecificationsTable';
import { ProductStoreAvailabilityCard } from '@/components/product/ProductStoreAvailabilityCard';
import { VariantSelector } from '@/components/product/VariantSelector';
import { CrossSellComboSection } from '@/components/product/CrossSellComboSection';
import { ProductReviewsSection } from '@/components/product/ProductReviewsSection';
import { EmptyState, LoadingState } from '@/components/ui/StateViews';
import {
  formatCurrencyVnd,
  getProductTypeLabel,
} from '@/utils/formatters';
import {
  extractSelectableDimensions,
  getSkuAttrValue,
  getSkuColor,
  resolveMatchingSku,
} from '@/utils/variantAttributes';

export const ProductDetailPage: React.FC = () => {
  const { slug } = useParams<{ slug: string }>();
  const navigate = useNavigate();
  const { latitude, longitude, locationLabel, isLocating, detectBrowserGps } =
    useLocationStore();
  const { addItem, setOrderChannel, setSelectedStoreId } = useCartStore();
  const { user } = useAuthStore();
  const showToast = useUiStore((s) => s.showToast);
  const catalogProducts = useCatalogStore((s) => s.products);

  const [product, setProduct] = useState<Product | undefined>();
  const [selectedAttributes, setSelectedAttributes] = useState<
    Record<string, string>
  >({});
  const [directSelectedSku, setDirectSelectedSku] = useState<ProductSku | null>(
    null
  );
  const [buyQuantity, setBuyQuantity] = useState<number>(1);
  const [isLoading, setIsLoading] = useState<boolean>(true);
  const [storesWithStock, setStoresWithStock] = useState<
    StoreAvailabilityWithDistance[]
  >([]);
  const [skuStockOverride, setSkuStockOverride] = useState<
    Record<number, number>
  >({});

  useEffect(() => {
    if (!slug) return;
    setIsLoading(true);
    window.scrollTo({ top: 0, behavior: 'smooth' });
    productService.getProductBySlugOrId(slug).then((found) => {
      setProduct(found);
      setSkuStockOverride({});
      if (found && found.skus.length > 0) {
        const activeSkus = found.skus.filter((s) => s.isActive !== false);
        const preferredSku =
          activeSkus.find((s) => (s.availableQuantity ?? 0) > 0) ||
          activeSkus[0] ||
          found.skus[0];
        const dims = extractSelectableDimensions(found.skus);
        const initAttrs: Record<string, string> = {};
        for (const d of dims) {
          const val = getSkuAttrValue(preferredSku, d.canonicalKey);
          if (val) initAttrs[d.canonicalKey] = val;
        }
        setSelectedAttributes(initAttrs);
        setDirectSelectedSku(preferredSku);
      } else {
        setSelectedAttributes({});
        setDirectSelectedSku(null);
      }
      setBuyQuantity(1);
      setIsLoading(false);
    });
  }, [slug]);

  const dimensions = useMemo(
    () => (product ? extractSelectableDimensions(product.skus) : []),
    [product]
  );

  const resolvedSku = useMemo<ProductSku | null>(() => {
    if (!product || product.skus.length === 0) return null;
    if (dimensions.length === 0) {
      return (
        directSelectedSku ||
        product.skus.find((s) => s.isActive !== false) ||
        null
      );
    }
    return resolveMatchingSku(product.skus, dimensions, selectedAttributes);
  }, [product, dimensions, selectedAttributes, directSelectedSku]);

  useEffect(() => {
    if (!resolvedSku) {
      setStoresWithStock([]);
      return;
    }
    storeLocatorService
      .findStoresWithStockBySku(latitude, longitude, resolvedSku.id, buyQuantity)
      .then((list) => {
        setStoresWithStock(list);
        const total = list.reduce((sum, st) => sum + st.availableQuantity, 0);
        setSkuStockOverride((prev) => ({ ...prev, [resolvedSku.id]: total }));
      });
  }, [latitude, longitude, resolvedSku, buyQuantity]);

  const handleSelectAttribute = (canonicalKey: string, value: string) => {
    setSelectedAttributes((prev) => ({
      ...prev,
      [canonicalKey]: value,
    }));
    setBuyQuantity(1);
  };

  const handleSelectSkuDirect = (sku: ProductSku) => {
    const nextAttrs: Record<string, string> = {};
    for (const d of dimensions) {
      const val = getSkuAttrValue(sku, d.canonicalKey);
      if (val) nextAttrs[d.canonicalKey] = val;
    }
    setSelectedAttributes(nextAttrs);
    setDirectSelectedSku(sku);
    setBuyQuantity(1);
  };

  const relatedProducts = useMemo(() => {
    if (!product) return [];
    const others = catalogProducts.filter((p) => p.id !== product.id);
    const sameCatOrBrand = others.filter(
      (p) =>
        p.categoryId === product.categoryId || p.brandId === product.brandId
    );
    return (sameCatOrBrand.length > 0 ? sameCatOrBrand : others).slice(0, 4);
  }, [product, catalogProducts]);

  if (isLoading) {
    return <LoadingState message="Đang tải thông tin sản phẩm..." rows={3} />;
  }

  if (!product || product.skus.length === 0) {
    return (
      <EmptyState
        title="Không tìm thấy sản phẩm"
        description="Sản phẩm bạn đang tìm không tồn tại hoặc đã ngừng kinh doanh."
        action={
          <Link
            to="/"
            className="inline-flex items-center gap-2 h-10 px-4 rounded-xl bg-primary text-on-primary text-caption font-semibold no-underline shadow-button"
          >
            <ArrowLeft className="w-4 h-4" />
            <span>Quay lại danh sách sản phẩm</span>
          </Link>
        }
      />
    );
  }

  const nearestAvailableStore = storesWithStock.find(
    (s) => s.isInStockForRequestedQty
  );
  const nearestClickCollectStore = storesWithStock.find(
    (s) => s.isInStockForRequestedQty && s.canClickAndCollect !== false
  );
  const totalAvailableAcrossChain = resolvedSku
    ? storesWithStock.length > 0
      ? storesWithStock.reduce((sum, s) => sum + s.availableQuantity, 0)
      : resolvedSku.availableQuantity ?? 0
    : 0;
  const inStockBranchCount = storesWithStock.filter(
    (s) => s.availableQuantity > 0
  ).length;

  const flashSaleSlotsLeft =
    resolvedSku?.flashSaleRemaining ??
    (resolvedSku?.flashSaleQuota !== undefined && resolvedSku?.flashSaleQuota !== null
      ? Math.max(0, resolvedSku.flashSaleQuota - (resolvedSku.flashSaleSold || 0))
      : null);

  const isFlashSaleSku = Boolean(
    resolvedSku?.flashSalePrice &&
      resolvedSku.flashSalePrice < resolvedSku.salePrice &&
      (flashSaleSlotsLeft ?? 1) > 0
  );
  const effectiveUnitPrice = resolvedSku
    ? isFlashSaleSku
      ? resolvedSku.flashSalePrice!
      : resolvedSku.salePrice
    : product.minPrice;

  const hasDiscount = resolvedSku
    ? resolvedSku.listPrice > effectiveUnitPrice
    : false;
  const discountPercent =
    hasDiscount && resolvedSku
      ? Math.round(
          ((resolvedSku.listPrice - effectiveUnitPrice) /
            resolvedSku.listPrice) *
            100
        )
      : 0;
  const discountAmount =
    hasDiscount && resolvedSku
      ? resolvedSku.listPrice - effectiveUnitPrice
      : 0;

  const selectedColorForGallery =
    selectedAttributes['color'] || getSkuColor(resolvedSku) || null;

  const canPurchase =
    Boolean(resolvedSku) &&
    totalAvailableAcrossChain > 0 &&
    buyQuantity >= 1 &&
    buyQuantity <= totalAvailableAcrossChain;

  const ensureCustomerForCart = (): boolean => {
    if (!user) {
      showToast('Vui lòng đăng nhập để thêm sản phẩm vào giỏ hàng.', 'info');
      navigate('/login', { state: { from: `/products/${product.slug}` } });
      return false;
    }
    if (user.role !== 'CUSTOMER') {
      showToast(
        'Tài khoản quản lý không sử dụng giỏ hàng mua lẻ. Vui lòng dùng tài khoản khách hàng.',
        'info'
      );
      return false;
    }
    return true;
  };

  const resolveSelectedThumbnail = (sku: ProductSku): string => {
    if (sku.thumbnailUrl) return sku.thumbnailUrl;
    const skuColor = getSkuColor(sku);
    if (skuColor && product.images) {
      const colorImg = product.images.find(
        (im) =>
          im.colorLabel &&
          im.colorLabel.trim().toLowerCase() === skuColor.toLowerCase()
      );
      if (colorImg?.imageUrl) return colorImg.imageUrl;
    }
    return product.thumbnailUrl;
  };

  const buildCartPayload = (sku: ProductSku) => ({
    skuId: sku.id,
    productId: product.id,
    productSlug: product.slug,
    productName: product.name,
    skuName: sku.name,
    skuCode: sku.skuCode,
    variantAttributes: sku.variantAttributes,
    productType: product.productType,
    requiresSerial: product.requiresSerial,
    unitPrice: effectiveUnitPrice,
    listPrice: sku.listPrice,
    quantity: buyQuantity,
    thumbnailUrl: resolveSelectedThumbnail(sku),
  });

  const handleAddToCartOnly = async () => {
    if (!resolvedSku || !canPurchase) return;
    if (!ensureCustomerForCart()) return;
    try {
      await addItem(buildCartPayload(resolvedSku), buyQuantity);
      showToast(
        `Đã thêm ${buyQuantity}x "${product.name} (${resolvedSku.name})" vào giỏ hàng.`,
        'success'
      );
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể thêm vào giỏ hàng.'), 'warning');
    }
  };

  const handleBuyDelivery = async (
    preferredStore?: StoreAvailabilityWithDistance
  ) => {
    if (!resolvedSku || !canPurchase) return;
    if (!ensureCustomerForCart()) return;
    try {
      await addItem(buildCartPayload(resolvedSku), buyQuantity);
      setOrderChannel('DELIVERY');
      if (preferredStore) {
        setSelectedStoreId(preferredStore.id);
      }
      navigate('/cart');
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể đặt mua lúc này.'), 'warning');
    }
  };

  const handleBuyClickAndCollect = async (
    pickupStore?: StoreAvailabilityWithDistance
  ) => {
    if (!resolvedSku || !canPurchase) return;
    if (!ensureCustomerForCart()) return;
    const targetStore = pickupStore || nearestClickCollectStore || nearestAvailableStore;
    try {
      await addItem(buildCartPayload(resolvedSku), buyQuantity);
      setOrderChannel('CLICK_AND_COLLECT');
      if (targetStore) {
        setSelectedStoreId(targetStore.id);
        navigate(`/cart?channel=CLICK_AND_COLLECT&pickupStoreId=${targetStore.id}`);
      } else {
        navigate('/cart?channel=CLICK_AND_COLLECT');
      }
    } catch (err) {
      showToast(getApiErrorMessage(err, 'Không thể đặt giữ hàng lúc này.'), 'warning');
    }
  };

  return (
    <motion.div
      initial={{ opacity: 0, y: 8 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ duration: 0.2 }}
      className="space-y-7"
    >
      {/* Breadcrumb */}
      <nav className="flex items-center gap-1.5 text-caption text-fg-muted flex-wrap">
        <Link to="/" className="hover:text-fg no-underline">
          Trang chủ
        </Link>
        <ChevronRight className="w-3.5 h-3.5 text-fg-subtle" />
        <Link
          to={`/?type=${product.productType}`}
          className="hover:text-fg no-underline"
        >
          {getProductTypeLabel(product.productType)}
        </Link>
        <ChevronRight className="w-3.5 h-3.5 text-fg-subtle" />
        <span className="text-fg font-semibold truncate max-w-xs sm:max-w-md">
          {product.name}
        </span>
      </nav>

      {/* Title Bar */}
      <div className="pb-3 border-b border-line flex flex-col sm:flex-row sm:items-center justify-between gap-2">
        <div className="space-y-1">
          <div className="flex items-center gap-2 flex-wrap">
            <span className="px-2.5 py-0.5 rounded-lg bg-accent-tint text-accent-strong border border-accent-strong/30 text-caption font-semibold">
              {product.brandName}
            </span>
            <h1 className="m-0 text-title font-bold text-fg">{product.name}</h1>
          </div>
          <p className="text-caption text-fg-muted m-0">
            {resolvedSku ? (
              <>
                Mã phiên bản:{' '}
                <strong className="mono text-fg">{resolvedSku.skuCode}</strong> •{' '}
                <span>{resolvedSku.name}</span>
              </>
            ) : (
              <span>Vui lòng chọn tổ hợp màu sắc / dung lượng đang kinh doanh</span>
            )}
          </p>
        </div>

        <div className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-container border border-line text-fg text-caption font-semibold self-start sm:self-center">
          <Star className="w-4 h-4 fill-warning text-warning" />
          <span className="mono">{product.ratingAvg}</span>
          <span className="text-fg-muted">({product.ratingCount} đánh giá)</span>
        </div>
      </div>

      {/* 12-Col Detail Grid */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        <div className="lg:col-span-5">
          <ProductGalleryAndSpecs
            product={product}
            selectedSku={resolvedSku}
            selectedColor={selectedColorForGallery}
            hasDiscount={hasDiscount}
            discountPercent={discountPercent}
          />
        </div>

        <div className="lg:col-span-7 space-y-5">
          {product.shortDescription && (
            <div className="rounded-2xl border border-line bg-container p-4 text-meta text-fg-muted">
              {product.shortDescription}
            </div>
          )}

          {/* Hiển thị danh sách dòng điện thoại tương thích đối với Phụ kiện / Linh kiện */}
          {product.compatibleDeviceNames && product.compatibleDeviceNames.length > 0 && (
            <div className="rounded-2xl border border-accent-strong/25 bg-accent-tint/30 p-3.5 space-y-2">
              <div className="flex items-center gap-1.5 text-caption font-bold text-fg">
                <Smartphone className="w-4 h-4 text-accent-strong" />
                <span>Dòng điện thoại tương thích:</span>
              </div>
              <div className="flex flex-wrap gap-1.5">
                {product.compatibleDeviceNames.map((modelName) => (
                  <span
                    key={modelName}
                    className="px-2.5 py-0.5 rounded-lg bg-container border border-line text-[11.5px] font-semibold text-fg"
                  >
                    {modelName}
                  </span>
                ))}
              </div>
            </div>
          )}

          {/* Price Card */}
          <div className="p-5 rounded-3xl bg-container border border-line shadow-sm flex flex-col sm:flex-row sm:items-center justify-between gap-4">
            <div>
              {resolvedSku ? (
                <>
                  <div className="flex items-center gap-2 flex-wrap">
                    <span className="text-caption text-fg-muted font-medium">
                      Giá bán phiên bản {resolvedSku.name}
                    </span>
                    {isFlashSaleSku && (
                      <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-lg bg-danger text-white text-[11px] font-bold">
                        <Zap className="w-3 h-3 fill-current" />
                        <span>
                          {flashSaleSlotsLeft !== null
                            ? `Giờ vàng còn ${flashSaleSlotsLeft} suất`
                            : 'Ưu đãi Giờ vàng'}
                        </span>
                      </span>
                    )}
                  </div>
                  <div className="flex items-baseline gap-3 flex-wrap mt-1">
                    <span className="text-display font-bold mono text-danger">
                      {formatCurrencyVnd(effectiveUnitPrice)}
                    </span>
                    {hasDiscount && (
                      <span className="text-section mono text-fg-subtle line-through">
                        {formatCurrencyVnd(resolvedSku.listPrice)}
                      </span>
                    )}
                  </div>
                  {hasDiscount && (
                    <div className="mt-1 inline-flex items-center gap-1.5 text-caption font-semibold text-success">
                      <Sparkles className="w-3.5 h-3.5" />
                      <span>
                        Tiết kiệm {formatCurrencyVnd(discountAmount)} (-
                        {discountPercent}%)
                      </span>
                    </div>
                  )}
                </>
              ) : (
                <>
                  <div className="text-caption text-fg-muted font-medium">
                    Khoảng giá dòng sản phẩm
                  </div>
                  <div className="flex items-baseline gap-2 flex-wrap mt-1">
                    <span className="text-display font-bold mono text-danger">
                      {formatCurrencyVnd(product.minPrice)}
                    </span>
                    {product.maxPrice > product.minPrice && (
                      <span className="text-section mono text-fg-muted">
                        – {formatCurrencyVnd(product.maxPrice)}
                      </span>
                    )}
                  </div>
                </>
              )}
            </div>

            <div className="text-left sm:text-right space-y-1">
              {!resolvedSku ? (
                <span className="inline-flex items-center gap-1.5 px-3 py-1 rounded-xl text-caption font-bold bg-warning-tint text-warning">
                  <AlertTriangle className="w-4 h-4" />
                  <span>Không kinh doanh bản này</span>
                </span>
              ) : totalAvailableAcrossChain > 0 ? (
                <span className="inline-flex items-center gap-1.5 px-3 py-1 rounded-xl text-caption font-bold bg-success-tint text-success">
                  <CheckCircle2 className="w-4 h-4" />
                  <span>
                    Còn hàng
                    {inStockBranchCount > 0
                      ? ` tại ${inStockBranchCount} cửa hàng`
                      : ` (${totalAvailableAcrossChain} sản phẩm)`}
                  </span>
                </span>
              ) : (
                <span className="inline-flex items-center gap-1.5 px-3 py-1 rounded-xl text-caption font-bold bg-danger-tint text-danger">
                  <XCircle className="w-4 h-4" />
                  <span>Tạm hết hàng</span>
                </span>
              )}
              <div className="text-[11.5px] text-fg-subtle">
                Đã gồm {product.vatRate}% VAT • Bảo hành {product.warrantyMonths}{' '}
                tháng
              </div>
            </div>
          </div>

          {/* Structured Multi-Dimension Variant Selector */}
          <VariantSelector
            skus={product.skus}
            images={product.images}
            dimensions={dimensions}
            selectedAttributes={selectedAttributes}
            resolvedSku={resolvedSku}
            skuStockOverride={skuStockOverride}
            onSelectAttribute={handleSelectAttribute}
            onSelectSkuDirect={handleSelectSkuDirect}
          />

          {/* Store Availability */}
          {resolvedSku && (
            <ProductStoreAvailabilityCard
              storesWithStock={storesWithStock}
              nearestAvailableStore={nearestAvailableStore}
              latitude={latitude}
              longitude={longitude}
              locationLabel={locationLabel}
              isLocating={isLocating}
              onDetectGps={detectBrowserGps}
              onSelectStoreForOrder={(st) => handleBuyDelivery(st)}
              onSelectStoreForClickAndCollect={(st) => handleBuyClickAndCollect(st)}
            />
          )}

          {/* Buy Actions */}
          <div className="rounded-3xl border border-line bg-container p-5 space-y-4 shadow-sm">
            <div className="flex items-center justify-between gap-3">
              <div className="space-y-0.5">
                <span className="text-caption font-semibold text-fg block">
                  Số lượng đặt mua:
                </span>
                {resolvedSku && totalAvailableAcrossChain > 0 && (
                  <span className="text-[11px] text-fg-subtle">
                    Khả dụng toàn hệ thống: {totalAvailableAcrossChain} sản phẩm
                  </span>
                )}
              </div>
              <div className="inline-flex items-center rounded-xl border border-line bg-muted/40 p-1">
                <button
                  type="button"
                  disabled={!canPurchase || buyQuantity <= 1}
                  onClick={() => setBuyQuantity((q) => Math.max(1, q - 1))}
                  className="w-8 h-8 rounded-lg hover:bg-container disabled:opacity-40 flex items-center justify-center text-fg cursor-pointer"
                >
                  <Minus className="w-3.5 h-3.5" />
                </button>
                <span className="w-10 text-center mono font-bold text-meta text-fg">
                  {buyQuantity}
                </span>
                <button
                  type="button"
                  disabled={
                    !canPurchase || buyQuantity >= totalAvailableAcrossChain
                  }
                  onClick={() =>
                    setBuyQuantity((q) =>
                      Math.min(Math.max(1, totalAvailableAcrossChain), q + 1)
                    )
                  }
                  className="w-8 h-8 rounded-lg hover:bg-container disabled:opacity-40 flex items-center justify-center text-fg cursor-pointer"
                >
                  <Plus className="w-3.5 h-3.5" />
                </button>
              </div>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-12 gap-2.5">
              <button
                type="button"
                onClick={() => handleBuyDelivery(nearestAvailableStore)}
                disabled={!canPurchase}
                className="sm:col-span-5 h-13 px-4 py-2.5 rounded-2xl bg-danger text-white hover:opacity-95 disabled:opacity-40 disabled:cursor-not-allowed transition-opacity flex flex-col items-center justify-center shadow-button cursor-pointer"
              >
                <span className="font-bold text-caption sm:text-meta flex items-center gap-1.5">
                  <Truck className="w-4 h-4" />
                  <span>
                    {!resolvedSku
                      ? 'CHỌN PHIÊN BẢN'
                      : totalAvailableAcrossChain === 0
                      ? 'TẠM HẾT HÀNG'
                      : 'MUA GIAO TẬN NƠI'}
                  </span>
                </span>
                <span className="text-[10.5px] opacity-90">
                  Giao nhanh từ shop gần bạn
                </span>
              </button>

              <button
                type="button"
                onClick={() => handleBuyClickAndCollect(nearestClickCollectStore)}
                disabled={!canPurchase || !nearestClickCollectStore}
                className="sm:col-span-4 h-13 px-3 py-2.5 rounded-2xl bg-primary text-on-primary hover:opacity-95 disabled:opacity-40 disabled:cursor-not-allowed transition-opacity flex flex-col items-center justify-center shadow-button cursor-pointer"
              >
                <span className="font-bold text-caption flex items-center gap-1.5">
                  <Store className="w-4 h-4 text-accent" />
                  <span>NHẬN TẠI SHOP</span>
                </span>
                <span className="text-[10.5px] opacity-85">
                  Giữ máy miễn phí 24 giờ
                </span>
              </button>

              <button
                type="button"
                onClick={handleAddToCartOnly}
                disabled={!canPurchase}
                className="sm:col-span-3 h-13 px-3 py-2.5 rounded-2xl border border-line-strong bg-container hover:bg-hover text-fg disabled:opacity-40 disabled:cursor-not-allowed transition-colors flex flex-col items-center justify-center cursor-pointer"
              >
                <span className="font-bold text-caption flex items-center gap-1">
                  <ShoppingCart className="w-4 h-4 text-accent-strong" />
                  <span>THÊM GIỎ</span>
                </span>
                <span className="text-[10.5px] text-fg-muted">
                  Mua nhiều món
                </span>
              </button>
            </div>
          </div>
        </div>
      </div>

      {/* Gợi ý Mua kèm Phụ kiện Trợ giá (CN 23) */}
      <CrossSellComboSection
        mainProduct={product}
        selectedMainSku={resolvedSku}
        mainQuantity={buyQuantity}
      />

      {/* Dedicated Highlights, Detailed Product Article & Technical Specifications Grid */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        <div className="lg:col-span-7 space-y-6">
          <ProductHighlightsBox
            highlights={product.highlights}
            selectedSku={resolvedSku}
          />
          <ProductDescriptionArticle
            productName={product.name}
            description={product.description}
            selectedSku={resolvedSku}
            warrantyMonths={product.warrantyMonths}
          />
        </div>

        <div className="lg:col-span-5 lg:sticky lg:top-24">
          <ProductSpecificationsTable
            product={product}
            selectedSku={resolvedSku}
          />
        </div>
      </div>

      {/* Map Locator */}
      {resolvedSku && (
        <section className="rounded-3xl border border-line bg-container p-5 space-y-3">
          <h2 className="m-0 text-section font-bold text-fg">
            Bản đồ cửa hàng có sẵn sản phẩm
          </h2>
          <StoreMapLocator
            userLat={latitude}
            userLng={longitude}
            userLocationLabel={locationLabel}
            stores={storesWithStock}
            productLabel={`${product.name} (${resolvedSku.name})`}
          />
        </section>
      )}

      {/* Hệ thống Đánh giá & Nhận xét Thực tế (CN 31, CN 32, CN 33) */}
      <ProductReviewsSection
        productId={product.id}
        productName={product.name}
      />

      {/* Related Products */}
      {relatedProducts.length > 0 && (
        <section className="space-y-4">
          <h2 className="m-0 text-section font-bold text-fg">
            Sản phẩm tương tự
          </h2>
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
            {relatedProducts.map((p) => (
              <ProductCard key={p.id} product={p} />
            ))}
          </div>
        </section>
      )}
    </motion.div>
  );
};
