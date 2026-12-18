import React, { useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { AnimatePresence, motion } from 'framer-motion';
import {
  ArrowRight,
  ChevronLeft,
  ChevronRight,
  Cpu,
  Flame,
  Headphones,
  MapPin,
  ShieldCheck,
  Smartphone,
  Store as StoreIcon,
  Truck,
} from 'lucide-react';
import { Category, Product, StoreAvailabilityWithDistance } from '@/types/models';
import { ProductType } from '@/types/enums';
import { formatCurrencyVnd, formatDistanceKm } from '@/utils/formatters';

interface HeroShowcaseSectionProps {
  allProducts: Product[];
  categories: Category[];
  nearestStore?: StoreAvailabilityWithDistance;
  locationLabel: string;
  onSelectType: (type: ProductType | 'ALL') => void;
  onSelectCategory: (slug: string, type: ProductType) => void;
}

export const HeroShowcaseSection: React.FC<HeroShowcaseSectionProps> = ({
  allProducts,
  categories,
  nearestStore,
  locationLabel,
  onSelectType,
  onSelectCategory,
}) => {
  const [activeIndex, setActiveIndex] = useState(0);
  const [paused, setPaused] = useState(false);

  const heroProducts = useMemo(() => {
    const flagships = allProducts.filter(
      (p) =>
        p.categorySlug === 'smartphone-flagship' ||
        p.categorySlug === 'dien-thoai-gap'
    );
    const pool =
      flagships.length >= 4
        ? flagships
        : allProducts.filter((p) => p.productType === 'PHONE');
    return (pool.length > 0 ? pool : allProducts).slice(0, 5);
  }, [allProducts]);

  useEffect(() => {
    if (paused || heroProducts.length <= 1) return;
    const timer = setInterval(() => {
      setActiveIndex((prev) => (prev + 1) % heroProducts.length);
    }, 5000);
    return () => clearInterval(timer);
  }, [paused, heroProducts.length]);

  const currentHero = heroProducts[activeIndex] || heroProducts[0];

  const categoryGroups = useMemo(() => {
    const productCounts = new Map<string, number>();
    for (const p of allProducts) {
      if (p.categorySlug) {
        productCounts.set(p.categorySlug, (productCounts.get(p.categorySlug) || 0) + 1);
      }
    }

    const roots: Array<{
      type: ProductType;
      rootSlug: string;
      title: string;
      icon: React.ElementType;
    }> = [
      {
        type: 'PHONE',
        rootSlug: 'dien-thoai',
        title: 'Điện thoại di động',
        icon: Smartphone,
      },
      {
        type: 'ACCESSORY',
        rootSlug: 'phu-kien',
        title: 'Phụ kiện chính hãng',
        icon: Headphones,
      },
      {
        type: 'COMPONENT',
        rootSlug: 'linh-kien',
        title: 'Linh kiện thay thế',
        icon: Cpu,
      },
    ];

    return roots.map((r) => {
      const rootCat = categories.find((c) => c.slug === r.rootSlug);
      const children = rootCat
        ? categories
            .filter(
              (c) =>
                c.parentId === rootCat.id && (productCounts.get(c.slug) || 0) > 0
            )
            .slice(0, 4)
        : [];
      return { ...r, children };
    });
  }, [allProducts, categories]);

  if (!currentHero) return null;

  const sku = currentHero.skus[0];
  const salePrice = sku ? sku.salePrice : currentHero.minPrice;
  const listPrice = sku ? sku.listPrice : currentHero.maxPrice;
  const discountAmount = listPrice > salePrice ? listPrice - salePrice : 0;

  return (
    <section className="grid grid-cols-1 lg:grid-cols-12 gap-4">
      {/* Left Category Navigation */}
      <div className="hidden lg:flex lg:col-span-3 rounded-3xl border border-line bg-container p-4 flex-col justify-between shadow-sm">
        <div className="space-y-3">
          {categoryGroups.map((group) => {
            const Icon = group.icon;
            return (
              <div key={group.type} className="space-y-1.5">
                <button
                  type="button"
                  onClick={() => onSelectType(group.type)}
                  className="w-full flex items-center justify-between px-2.5 py-1.5 rounded-xl hover:bg-hover text-left text-caption font-bold text-fg transition-colors cursor-pointer"
                >
                  <span className="inline-flex items-center gap-2">
                    <Icon className="w-4 h-4 text-accent-strong" />
                    <span>{group.title}</span>
                  </span>
                  <ChevronRight className="w-3.5 h-3.5 text-fg-subtle" />
                </button>
                <div className="flex flex-wrap gap-1 pl-2">
                  {group.children.map((sub) => (
                    <button
                      key={sub.id}
                      type="button"
                      onClick={() => onSelectCategory(sub.slug, group.type)}
                      className="px-2.5 py-1 rounded-lg bg-muted/60 hover:bg-hover border border-line text-[11.5px] font-medium text-fg-muted hover:text-fg transition-colors cursor-pointer"
                    >
                      {sub.name}
                    </button>
                  ))}
                </div>
              </div>
            );
          })}
        </div>

        <Link
          to="/stores"
          className="mt-3 p-3 rounded-2xl bg-accent-tint/70 border border-accent-strong/25 flex items-center justify-between text-caption font-semibold text-fg no-underline hover:bg-accent-tint transition-colors"
        >
          <span className="inline-flex items-center gap-2 truncate">
            <MapPin className="w-4 h-4 text-accent-strong shrink-0" />
            <span className="truncate">
              {nearestStore
                ? `${nearestStore.name} (${formatDistanceKm(nearestStore.distanceKm)})`
                : locationLabel}
            </span>
          </span>
          <ArrowRight className="w-3.5 h-3.5 text-accent-strong shrink-0" />
        </Link>
      </div>

      {/* Center Hero Carousel */}
      <div
        onMouseEnter={() => setPaused(true)}
        onMouseLeave={() => setPaused(false)}
        className="lg:col-span-6 rounded-3xl overflow-hidden border border-line relative p-6 sm:p-8 flex flex-col justify-between text-white min-h-[330px]"
        style={{
          background:
            'linear-gradient(135deg, #0f172a 0%, #1e1b4b 55%, #064e3b 100%)',
        }}
      >
        <AnimatePresence mode="wait">
          <motion.div
            key={currentHero.id}
            initial={{ opacity: 0, x: 14 }}
            animate={{ opacity: 1, x: 0 }}
            exit={{ opacity: 0, x: -14 }}
            transition={{ duration: 0.22 }}
            className="grid grid-cols-1 sm:grid-cols-12 gap-5 items-center my-auto"
          >
            <div className="sm:col-span-7 space-y-3">
              <span className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full bg-danger text-white text-[11px] font-bold uppercase tracking-wide">
                <Flame className="w-3.5 h-3.5" />
                <span>Ưu đãi nổi bật</span>
              </span>

              <h2 className="m-0 text-title sm:text-[26px] font-extrabold leading-tight text-white">
                {currentHero.name}
              </h2>

              <p className="m-0 text-caption text-white/80 line-clamp-2">
                {currentHero.shortDescription}
              </p>

              <div className="pt-1">
                <div className="flex items-baseline gap-2.5 flex-wrap">
                  <span className="text-[24px] font-extrabold mono text-[#70FC8E]">
                    {formatCurrencyVnd(salePrice)}
                  </span>
                  {discountAmount > 0 && (
                    <span className="text-caption mono text-white/60 line-through">
                      {formatCurrencyVnd(listPrice)}
                    </span>
                  )}
                </div>
              </div>

              <div className="pt-2">
                <Link
                  to={`/products/${currentHero.slug}`}
                  className="inline-flex items-center gap-2 h-10 px-5 rounded-xl bg-white text-slate-950 text-caption font-bold no-underline hover:opacity-95 transition-opacity"
                >
                  <span>Xem chi tiết</span>
                  <ArrowRight className="w-4 h-4" />
                </Link>
              </div>
            </div>

            <div className="sm:col-span-5 flex items-center justify-center">
              <Link
                to={`/products/${currentHero.slug}`}
                className="w-44 h-44 sm:w-48 sm:h-48 rounded-3xl bg-white/95 p-4 flex items-center justify-center shadow-lg"
              >
                <img
                  src={sku?.thumbnailUrl || currentHero.thumbnailUrl}
                  alt={currentHero.name}
                  className="max-w-full max-h-full object-contain"
                />
              </Link>
            </div>
          </motion.div>
        </AnimatePresence>

        {heroProducts.length > 1 && (
          <div className="pt-4 flex items-center justify-between">
            <div className="flex items-center gap-1.5">
              {heroProducts.map((p, idx) => (
                <button
                  key={p.id}
                  type="button"
                  aria-label={`Chuyển đến sản phẩm ${idx + 1}`}
                  onClick={() => setActiveIndex(idx)}
                  className={`h-2 rounded-full transition-all cursor-pointer ${
                    idx === activeIndex ? 'w-6 bg-[#70FC8E]' : 'w-2 bg-white/35'
                  }`}
                />
              ))}
            </div>
            <div className="flex items-center gap-1.5">
              <button
                type="button"
                aria-label="Sản phẩm trước"
                onClick={() =>
                  setActiveIndex(
                    (prev) => (prev - 1 + heroProducts.length) % heroProducts.length
                  )
                }
                className="w-8 h-8 rounded-lg bg-white/10 hover:bg-white/20 flex items-center justify-center text-white cursor-pointer"
              >
                <ChevronLeft className="w-4 h-4" />
              </button>
              <button
                type="button"
                aria-label="Sản phẩm tiếp theo"
                onClick={() =>
                  setActiveIndex((prev) => (prev + 1) % heroProducts.length)
                }
                className="w-8 h-8 rounded-lg bg-white/10 hover:bg-white/20 flex items-center justify-center text-white cursor-pointer"
              >
                <ChevronRight className="w-4 h-4" />
              </button>
            </div>
          </div>
        )}
      </div>

      {/* Right Value Cards */}
      <div className="lg:col-span-3 grid grid-cols-1 sm:grid-cols-3 lg:grid-cols-1 gap-3">
        <div className="rounded-3xl border border-line bg-container p-4 flex items-start gap-3 shadow-sm">
          <div className="w-10 h-10 rounded-2xl bg-accent-tint text-accent-strong flex items-center justify-center shrink-0">
            <StoreIcon className="w-5 h-5" />
          </div>
          <div className="min-w-0">
            <div className="text-caption font-bold text-fg">
              Cửa hàng gần bạn nhất
            </div>
            <div className="text-[12px] text-fg-muted mt-0.5 line-clamp-2">
              {nearestStore
                ? `${nearestStore.name} (${formatDistanceKm(nearestStore.distanceKm)})`
                : 'Chọn vị trí để xem tồn kho gần nhất'}
            </div>
          </div>
        </div>

        <div className="rounded-3xl border border-line bg-container p-4 flex items-start gap-3 shadow-sm">
          <div className="w-10 h-10 rounded-2xl bg-info-tint text-info flex items-center justify-center shrink-0">
            <Truck className="w-5 h-5" />
          </div>
          <div>
            <div className="text-caption font-bold text-fg">
              Miễn phí vận chuyển
            </div>
            <div className="text-[12px] text-fg-muted mt-0.5">
              Áp dụng cho mọi đơn đặt hàng từ 10.000.000₫
            </div>
          </div>
        </div>

        <Link
          to="/warranty"
          className="rounded-3xl border border-line bg-container hover:border-line-strong p-4 flex items-start gap-3 shadow-sm no-underline transition-colors"
        >
          <div className="w-10 h-10 rounded-2xl bg-warning-tint text-warning flex items-center justify-center shrink-0">
            <ShieldCheck className="w-5 h-5" />
          </div>
          <div>
            <div className="text-caption font-bold text-fg">
              Tra cứu bảo hành online
            </div>
            <div className="text-[12px] text-fg-muted mt-0.5">
              Kiểm tra nhanh hạn bảo hành theo mã IMEI 15 số
            </div>
          </div>
        </Link>
      </div>
    </section>
  );
};
