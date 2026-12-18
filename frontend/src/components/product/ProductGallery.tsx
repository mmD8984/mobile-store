import React, { useEffect, useMemo, useState } from 'react';
import { AnimatePresence, motion } from 'framer-motion';
import {
  ChevronLeft,
  ChevronRight,
  ImageOff,
  Maximize2,
  ShieldCheck,
  X,
} from 'lucide-react';
import { ProductImage, ProductSku } from '@/types/models';
import { ConcentricRipple } from '@/components/ui/ConcentricRipple';
import { getSkuColor, sameAttrValue } from '@/utils/variantAttributes';

export interface ProductGalleryProps {
  productName: string;
  thumbnailUrl?: string | null;
  images?: ProductImage[];
  skus?: ProductSku[];
  selectedSku?: ProductSku | null;
  selectedColor?: string | null;
  hasDiscount?: boolean;
  discountPercent?: number;
  warrantyMonths?: number;
}

interface GallerySlide {
  url: string;
  alt: string;
  colorLabel?: string | null;
}

export const ProductGallery: React.FC<ProductGalleryProps> = ({
  productName,
  thumbnailUrl,
  images = [],
  skus = [],
  selectedSku,
  selectedColor,
  hasDiscount = false,
  discountPercent = 0,
  warrantyMonths = 0,
}) => {
  const effectiveColor = useMemo(
    () => selectedColor || getSkuColor(selectedSku) || '',
    [selectedColor, selectedSku]
  );

  const slides = useMemo<GallerySlide[]>(() => {
    const result: GallerySlide[] = [];
    const seenUrls = new Set<string>();

    const pushSlide = (
      url?: string | null,
      alt?: string | null,
      colorLabel?: string | null
    ) => {
      const clean = url?.trim();
      if (!clean || seenUrls.has(clean)) return;
      seenUrls.add(clean);
      result.push({
        url: clean,
        alt: alt?.trim() || productName,
        colorLabel: colorLabel || null,
      });
    };

    const sortedImages = [...images].sort((a, b) => {
      if (a.isPrimary !== b.isPrimary) return a.isPrimary ? -1 : 1;
      return (a.displayOrder ?? 0) - (b.displayOrder ?? 0);
    });

    if (effectiveColor) {
      // 1. Images explicitly tagged for the selected color
      sortedImages
        .filter((img) => sameAttrValue(img.colorLabel, effectiveColor))
        .forEach((img) => pushSlide(img.imageUrl, img.altText, img.colorLabel));

      // 2. Selected SKU thumbnail (or any SKU of the same color)
      if (selectedSku?.thumbnailUrl) {
        pushSlide(selectedSku.thumbnailUrl, `${productName} - ${effectiveColor}`, effectiveColor);
      } else {
        const sameColorSku = skus.find(
          (s) => sameAttrValue(getSkuColor(s), effectiveColor) && s.thumbnailUrl
        );
        if (sameColorSku?.thumbnailUrl) {
          pushSlide(
            sameColorSku.thumbnailUrl,
            `${productName} - ${effectiveColor}`,
            effectiveColor
          );
        }
      }

      // 3. Shared multi-angle product detail images (neutral/unassigned color)
      sortedImages
        .filter((img) => !img.colorLabel && !img.skuId)
        .forEach((img) => pushSlide(img.imageUrl, img.altText, null));

      // 4. Other color variants at the end so user can still browse full gallery
      sortedImages
        .filter(
          (img) => img.colorLabel && !sameAttrValue(img.colorLabel, effectiveColor)
        )
        .forEach((img) => pushSlide(img.imageUrl, img.altText, img.colorLabel));
    } else {
      if (selectedSku?.thumbnailUrl) {
        pushSlide(selectedSku.thumbnailUrl, `${productName} - ${selectedSku.name}`);
      }
      sortedImages.forEach((img) =>
        pushSlide(img.imageUrl, img.altText, img.colorLabel)
      );
      pushSlide(thumbnailUrl, productName);
    }

    if (result.length === 0 && thumbnailUrl?.trim()) {
      pushSlide(thumbnailUrl, productName);
    }

    return result;
  }, [images, skus, selectedSku, effectiveColor, thumbnailUrl, productName]);

  const [activeIndex, setActiveIndex] = useState(0);
  const [failedUrls, setFailedUrls] = useState<Record<string, boolean>>({});
  const [lightboxOpen, setLightboxOpen] = useState(false);

  // Reset to the first image whenever the selected color or SKU changes
  useEffect(() => {
    setActiveIndex(0);
  }, [effectiveColor, selectedSku?.id]);

  const validSlides = useMemo(
    () => slides.filter((s) => !failedUrls[s.url]),
    [slides, failedUrls]
  );

  const safeIndex =
    validSlides.length > 0 ? Math.min(activeIndex, validSlides.length - 1) : 0;
  const currentSlide = validSlides[safeIndex] || null;

  const goPrev = () => {
    if (validSlides.length <= 1) return;
    setActiveIndex((prev) => (prev - 1 + validSlides.length) % validSlides.length);
  };

  const goNext = () => {
    if (validSlides.length <= 1) return;
    setActiveIndex((prev) => (prev + 1) % validSlides.length);
  };

  return (
    <div className="space-y-3.5">
      {/* Primary Stage */}
      <div className="relative aspect-square rounded-3xl bg-container border border-line p-6 flex items-center justify-center overflow-hidden shadow-sm group">
        <ConcentricRipple size="lg" tone="accent" />

        {currentSlide ? (
          <>
            <AnimatePresence mode="wait">
              <motion.img
                key={currentSlide.url}
                initial={{ opacity: 0, scale: 0.96 }}
                animate={{ opacity: 1, scale: 1 }}
                exit={{ opacity: 0, scale: 0.96 }}
                transition={{ duration: 0.18 }}
                src={currentSlide.url}
                alt={currentSlide.alt}
                onClick={() => setLightboxOpen(true)}
                onError={() =>
                  setFailedUrls((prev) => ({ ...prev, [currentSlide.url]: true }))
                }
                className="relative z-10 max-h-full max-w-full object-contain rounded-2xl cursor-zoom-in"
              />
            </AnimatePresence>

            {validSlides.length > 1 && (
              <>
                <button
                  type="button"
                  onClick={goPrev}
                  aria-label="Ảnh trước"
                  className="absolute left-3 top-1/2 -translate-y-1/2 z-20 w-9 h-9 rounded-full bg-container/90 backdrop-blur border border-line text-fg shadow-sm opacity-0 group-hover:opacity-100 focus:opacity-100 transition-opacity flex items-center justify-center hover:bg-hover cursor-pointer"
                >
                  <ChevronLeft className="w-4 h-4" />
                </button>
                <button
                  type="button"
                  onClick={goNext}
                  aria-label="Ảnh tiếp theo"
                  className="absolute right-3 top-1/2 -translate-y-1/2 z-20 w-9 h-9 rounded-full bg-container/90 backdrop-blur border border-line text-fg shadow-sm opacity-0 group-hover:opacity-100 focus:opacity-100 transition-opacity flex items-center justify-center hover:bg-hover cursor-pointer"
                >
                  <ChevronRight className="w-4 h-4" />
                </button>
              </>
            )}

            <div className="absolute bottom-3.5 left-4 right-4 z-20 flex items-center justify-between pointer-events-none">
              {currentSlide.colorLabel ? (
                <span className="px-2.5 py-1 rounded-xl bg-container/90 backdrop-blur border border-line text-[11.5px] font-semibold text-fg">
                  Màu: {currentSlide.colorLabel}
                </span>
              ) : (
                <span />
              )}

              <div className="inline-flex items-center gap-1.5">
                {validSlides.length > 1 && (
                  <span className="px-2.5 py-1 rounded-xl bg-container/90 backdrop-blur border border-line mono text-[11px] font-semibold text-fg-muted">
                    {safeIndex + 1} / {validSlides.length}
                  </span>
                )}
                <button
                  type="button"
                  onClick={() => setLightboxOpen(true)}
                  aria-label="Phóng to hình ảnh"
                  className="pointer-events-auto w-8 h-8 rounded-xl bg-container/90 backdrop-blur border border-line text-fg-muted hover:text-fg flex items-center justify-center cursor-pointer"
                >
                  <Maximize2 className="w-3.5 h-3.5" />
                </button>
              </div>
            </div>
          </>
        ) : (
          <div className="relative z-10 flex flex-col items-center justify-center text-center gap-2 p-6 text-fg-muted">
            <ImageOff className="w-10 h-10 text-fg-subtle" />
            <span className="text-caption font-semibold">
              Đang cập nhật hình ảnh thực tế cho sản phẩm này
            </span>
          </div>
        )}

        {hasDiscount && discountPercent > 0 && (
          <span className="absolute top-4 left-4 z-20 px-3 py-1 rounded-xl bg-danger text-white text-caption font-bold shadow-sm">
            -{discountPercent}%
          </span>
        )}

        {warrantyMonths > 0 && (
          <span className="absolute top-4 right-4 z-20 inline-flex items-center gap-1 px-3 py-1 rounded-xl bg-muted/90 backdrop-blur border border-line text-caption font-semibold text-fg">
            <ShieldCheck className="w-4 h-4 text-accent-strong" />
            Bảo hành {warrantyMonths} tháng
          </span>
        )}
      </div>

      {/* Thumbnail Strip */}
      {validSlides.length > 1 && (
        <div className="flex items-center gap-2 overflow-x-auto pb-1">
          {validSlides.map((slide, idx) => {
            const isActive = idx === safeIndex;
            return (
              <button
                key={`${slide.url}-${idx}`}
                type="button"
                onClick={() => setActiveIndex(idx)}
                title={
                  slide.colorLabel
                    ? `${productName} - ${slide.colorLabel}`
                    : `${productName} - Góc chụp ${idx + 1}`
                }
                className={`w-16 h-16 rounded-2xl p-1.5 border bg-container shrink-0 flex items-center justify-center transition-all cursor-pointer ${
                  isActive
                    ? 'border-fg ring-2 ring-accent-strong/30 shadow-sm'
                    : 'border-line opacity-75 hover:opacity-100 hover:border-line-strong'
                }`}
              >
                <img
                  src={slide.url}
                  alt={slide.alt}
                  loading="lazy"
                  className="max-w-full max-h-full object-contain rounded-lg"
                />
              </button>
            );
          })}
        </div>
      )}

      {/* Fullscreen Lightbox */}
      {lightboxOpen && currentSlide && (
        <div
          className="fixed inset-0 z-50 bg-black/80 backdrop-blur-sm flex items-center justify-center p-4"
          onClick={() => setLightboxOpen(false)}
        >
          <div
            className="relative max-w-3xl w-full bg-container rounded-3xl p-4 sm:p-6 shadow-2xl border border-line flex flex-col items-center gap-4"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="w-full flex items-center justify-between gap-3">
              <div className="min-w-0">
                <div className="font-bold text-meta text-fg truncate">
                  {productName}
                </div>
                {currentSlide.colorLabel && (
                  <div className="text-caption text-fg-muted">
                    Phiên bản màu: {currentSlide.colorLabel}
                  </div>
                )}
              </div>
              <button
                type="button"
                onClick={() => setLightboxOpen(false)}
                aria-label="Đóng xem ảnh"
                className="w-9 h-9 rounded-xl border border-line bg-muted/60 hover:bg-hover text-fg flex items-center justify-center cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="relative w-full aspect-[4/3] bg-muted/30 rounded-2xl flex items-center justify-center p-4 overflow-hidden">
              <img
                src={currentSlide.url}
                alt={currentSlide.alt}
                className="max-h-full max-w-full object-contain"
              />
              {validSlides.length > 1 && (
                <>
                  <button
                    type="button"
                    onClick={goPrev}
                    aria-label="Ảnh trước"
                    className="absolute left-3 top-1/2 -translate-y-1/2 w-10 h-10 rounded-full bg-container/90 border border-line text-fg flex items-center justify-center hover:bg-hover cursor-pointer"
                  >
                    <ChevronLeft className="w-5 h-5" />
                  </button>
                  <button
                    type="button"
                    onClick={goNext}
                    aria-label="Ảnh tiếp theo"
                    className="absolute right-3 top-1/2 -translate-y-1/2 w-10 h-10 rounded-full bg-container/90 border border-line text-fg flex items-center justify-center hover:bg-hover cursor-pointer"
                  >
                    <ChevronRight className="w-5 h-5" />
                  </button>
                </>
              )}
            </div>

            {validSlides.length > 1 && (
              <div className="flex items-center gap-2 overflow-x-auto max-w-full pb-1">
                {validSlides.map((slide, idx) => (
                  <button
                    key={`lb-${slide.url}-${idx}`}
                    type="button"
                    onClick={() => setActiveIndex(idx)}
                    className={`w-14 h-14 rounded-xl p-1 border bg-container shrink-0 flex items-center justify-center cursor-pointer ${
                      idx === safeIndex
                        ? 'border-fg ring-2 ring-accent-strong/30'
                        : 'border-line opacity-70 hover:opacity-100'
                    }`}
                  >
                    <img
                      src={slide.url}
                      alt={slide.alt}
                      className="max-w-full max-h-full object-contain rounded"
                    />
                  </button>
                ))}
              </div>
            )}
          </div>
        </div>
      )}
    </div>
  );
};
