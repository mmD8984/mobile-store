import React, { useEffect, useMemo, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { Flame, Headphones, Smartphone } from 'lucide-react';
import { ProductType } from '@/types/enums';
import {
  DeviceModelItem,
  Product,
  SpecFilterTemplateField,
  StoreAvailabilityWithDistance,
} from '@/types/models';
import { productService } from '@/services/productService';
import { storeLocatorService } from '@/services/storeLocatorService';
import { useLocationStore } from '@/store/useLocationStore';
import { useCatalogStore } from '@/store/useCatalogStore';
import { ProductCard } from '@/components/product/ProductCard';
import { HeroShowcaseSection } from '@/components/product/HeroShowcaseSection';
import { FlashSaleBannerSection } from '@/components/product/FlashSaleBannerSection';
import {
  PriceRangeFilter,
  ProductFilterBar,
  SortOption,
  StockFilter,
} from '@/components/product/ProductFilterBar';
import { Pagination } from '@/components/ui/Pagination';
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/StateViews';
import { Button } from '@/components/ui/Button';

const PAGE_SIZE = 16;

function getDiscountPercent(product: Product): number {
  const sku = product.skus[0];
  const sale = sku ? sku.salePrice : product.minPrice;
  const list = sku ? sku.listPrice : product.maxPrice;
  return list > sale ? Math.round(((list - sale) / list) * 100) : 0;
}

function parseInitialSpecs(searchParams: URLSearchParams): Record<string, string> {
  const specs: Record<string, string> = {};
  searchParams.forEach((value, key) => {
    if (key.startsWith('spec_') && value.trim()) {
      specs[key.slice(5)] = value.trim();
    }
  });
  return specs;
}

export const HomePage: React.FC = () => {
  const [searchParams, setSearchParams] = useSearchParams();
  const catalogSectionRef = useRef<HTMLElement>(null);

  const initialType = (searchParams.get('type') as ProductType | 'ALL') || 'ALL';
  const initialCategory = searchParams.get('cat') || 'ALL';
  const initialBrand = searchParams.get('brand') || 'ALL';
  const initialDeviceModel = searchParams.get('device') || 'ALL';
  const initialPrice = (searchParams.get('price') as PriceRangeFilter) || 'ALL';
  const initialMinPrice = searchParams.get('minPrice') || '';
  const initialMaxPrice = searchParams.get('maxPrice') || '';
  const initialStock = (searchParams.get('stock') as StockFilter) || 'ALL';
  const initialSort = (searchParams.get('sort') as SortOption) || 'DEFAULT';
  const initialKeyword = searchParams.get('q') || '';
  const initialPage = Math.max(1, Number(searchParams.get('page') || '1') || 1);

  const {
    products: allProducts,
    categories,
    brands: catalogBrands,
    isLoading,
    isLoaded,
    error: catalogError,
    fetchCatalog,
  } = useCatalogStore();

  const [selectedType, setSelectedType] = useState<ProductType | 'ALL'>(
    ['ALL', 'PHONE', 'COMPONENT', 'ACCESSORY'].includes(initialType)
      ? initialType
      : 'ALL'
  );
  const [selectedCategorySlug, setSelectedCategorySlug] =
    useState<string>(initialCategory);
  const [selectedBrand, setSelectedBrand] = useState<string>(initialBrand);
  const [selectedSpecs, setSelectedSpecs] = useState<Record<string, string>>(() =>
    parseInitialSpecs(searchParams)
  );
  const [deviceModels, setDeviceModels] = useState<DeviceModelItem[]>([]);
  const [selectedDeviceBrandSlug, setSelectedDeviceBrandSlug] = useState<string>('ALL');
  const [selectedDeviceModelSlug, setSelectedDeviceModelSlug] =
    useState<string>(initialDeviceModel);

  const [priceRange, setPriceRange] = useState<PriceRangeFilter>(
    initialMinPrice || initialMaxPrice ? 'CUSTOM' : initialPrice
  );
  const [customMinPrice, setCustomMinPrice] = useState<string>(initialMinPrice);
  const [customMaxPrice, setCustomMaxPrice] = useState<string>(initialMaxPrice);
  const [stockFilter, setStockFilter] = useState<StockFilter>(
    ['ALL', 'IN_STOCK', 'OUT_OF_STOCK'].includes(initialStock)
      ? initialStock
      : 'ALL'
  );
  const [sortBy, setSortBy] = useState<SortOption>(initialSort);
  const [keyword, setKeyword] = useState(initialKeyword);
  const [debouncedKeyword, setDebouncedKeyword] = useState(initialKeyword);
  const [currentPage, setCurrentPage] = useState(initialPage);

  // Kết quả phân trang trực tiếp từ PostgreSQL (/api/v1/products/paged)
  const [pagedProducts, setPagedProducts] = useState<Product[]>([]);
  const [totalFilteredElements, setTotalFilteredElements] = useState<number>(0);
  const [totalPages, setTotalPages] = useState<number>(1);
  const [isFetchingPage, setIsFetchingPage] = useState<boolean>(false);

  const [nearestStores, setNearestStores] = useState<
    StoreAvailabilityWithDistance[]
  >([]);
  const { latitude, longitude, locationLabel } = useLocationStore();

  useEffect(() => {
    if (!isLoaded) {
      fetchCatalog();
    }
  }, [isLoaded, fetchCatalog]);

  useEffect(() => {
    productService.getDeviceModels().then(setDeviceModels);
  }, []);

  useEffect(() => {
    const t = window.setTimeout(() => setDebouncedKeyword(keyword), 200);
    return () => window.clearTimeout(t);
  }, [keyword]);

  // Đồng bộ khi người dùng nhấp từ Header Navigation hoặc SearchBar
  useEffect(() => {
    const urlType = (searchParams.get('type') as ProductType | 'ALL') || 'ALL';
    const urlCat = searchParams.get('cat') || 'ALL';
    const urlQ = searchParams.get('q') || '';
    const urlDevice = searchParams.get('device') || 'ALL';
    if (['ALL', 'PHONE', 'COMPONENT', 'ACCESSORY'].includes(urlType)) {
      setSelectedType(urlType);
    }
    setSelectedCategorySlug(urlCat);
    setKeyword(urlQ);
    setSelectedDeviceModelSlug(urlDevice);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [
    searchParams.get('type'),
    searchParams.get('cat'),
    searchParams.get('q'),
    searchParams.get('device'),
  ]);

  useEffect(() => {
    const next = new URLSearchParams();
    if (selectedType !== 'ALL') next.set('type', selectedType);
    if (selectedCategorySlug !== 'ALL') next.set('cat', selectedCategorySlug);
    if (selectedBrand !== 'ALL') next.set('brand', selectedBrand);
    if (selectedDeviceModelSlug !== 'ALL') next.set('device', selectedDeviceModelSlug);
    if (keyword.trim()) next.set('q', keyword.trim());
    if (stockFilter !== 'ALL') next.set('stock', stockFilter);
    if (sortBy !== 'DEFAULT') next.set('sort', sortBy);
    if (priceRange === 'CUSTOM') {
      if (customMinPrice.trim()) next.set('minPrice', customMinPrice.trim());
      if (customMaxPrice.trim()) next.set('maxPrice', customMaxPrice.trim());
    } else if (priceRange !== 'ALL') {
      next.set('price', priceRange);
    }
    for (const [k, v] of Object.entries(selectedSpecs)) {
      if (v) next.set(`spec_${k}`, v);
    }
    if (currentPage > 1) next.set('page', String(currentPage));

    if (next.toString() !== searchParams.toString()) {
      setSearchParams(next, { replace: true });
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [
    selectedType,
    selectedCategorySlug,
    selectedBrand,
    selectedDeviceModelSlug,
    selectedSpecs,
    keyword,
    stockFilter,
    sortBy,
    priceRange,
    customMinPrice,
    customMaxPrice,
    currentPage,
  ]);

  useEffect(() => {
    storeLocatorService
      .findStoresWithStockBySku(latitude, longitude, undefined, 1)
      .then(setNearestStores);
  }, [latitude, longitude]);

  // Xác định template thông số kỹ thuật động từ danh mục đang chọn (CN 21)
  const activeSpecTemplate = useMemo<SpecFilterTemplateField[]>(() => {
    if (selectedCategorySlug !== 'ALL') {
      const cat = categories.find((c) => c.slug === selectedCategorySlug);
      if (cat?.specFilterTemplate && cat.specFilterTemplate.length > 0) {
        return cat.specFilterTemplate;
      }
      if (cat?.parentId) {
        const parent = categories.find((p) => p.id === cat.parentId);
        if (parent?.specFilterTemplate && parent.specFilterTemplate.length > 0) {
          return parent.specFilterTemplate;
        }
      }
    }
    if (selectedType === 'PHONE') {
      const phoneRoot = categories.find((c) => c.slug === 'dien-thoai');
      return phoneRoot?.specFilterTemplate ?? [];
    }
    if (selectedType === 'COMPONENT') {
      const compRoot = categories.find((c) => c.slug === 'linh-kien');
      return compRoot?.specFilterTemplate ?? [];
    }
    return [];
  }, [categories, selectedCategorySlug, selectedType]);

  // Tính toán khoảng giá gửi xuống SQL
  const resolvedPriceBounds = useMemo(() => {
    if (priceRange === 'UNDER_5M') return { minPrice: undefined, maxPrice: 4999999 };
    if (priceRange === 'FROM_5M_TO_10M') return { minPrice: 5000000, maxPrice: 10000000 };
    if (priceRange === 'FROM_10M_TO_20M') return { minPrice: 10000001, maxPrice: 20000000 };
    if (priceRange === 'OVER_20M') return { minPrice: 20000001, maxPrice: undefined };
    if (priceRange === 'CUSTOM') {
      const min = customMinPrice.trim() ? Number(customMinPrice) : undefined;
      const max = customMaxPrice.trim() ? Number(customMaxPrice) : undefined;
      return {
        minPrice: min !== undefined && !Number.isNaN(min) ? min : undefined,
        maxPrice: max !== undefined && !Number.isNaN(max) ? max : undefined,
      };
    }
    return { minPrice: undefined, maxPrice: undefined };
  }, [priceRange, customMinPrice, customMaxPrice]);

  // Truy vấn danh sách sản phẩm phân trang trực tiếp dưới PostgreSQL (Mục 2.4 + CN 21 + CN 22)
  useEffect(() => {
    let cancelled = false;
    setIsFetchingPage(true);

    const inStockParam =
      stockFilter === 'IN_STOCK'
        ? true
        : stockFilter === 'OUT_OF_STOCK'
        ? false
        : undefined;

    productService
      .getProductsPaged({
        keyword: debouncedKeyword,
        productType: selectedType,
        categorySlug: selectedCategorySlug,
        brandName: selectedBrand,
        deviceModelSlug: selectedDeviceModelSlug,
        specFilters: selectedSpecs,
        minPrice: resolvedPriceBounds.minPrice,
        maxPrice: resolvedPriceBounds.maxPrice,
        inStock: inStockParam,
        sortBy,
        page: currentPage,
        size: PAGE_SIZE,
      })
      .then((res) => {
        if (cancelled) return;
        setPagedProducts(res.items || []);
        setTotalFilteredElements(res.totalElements || 0);
        setTotalPages(Math.max(1, res.totalPages || 1));
      })
      .catch(() => {
        if (cancelled) return;
        setPagedProducts([]);
        setTotalFilteredElements(0);
        setTotalPages(1);
      })
      .finally(() => {
        if (!cancelled) setIsFetchingPage(false);
      });

    return () => {
      cancelled = true;
    };
  }, [
    debouncedKeyword,
    selectedType,
    selectedCategorySlug,
    selectedBrand,
    selectedDeviceModelSlug,
    selectedSpecs,
    resolvedPriceBounds.minPrice,
    resolvedPriceBounds.maxPrice,
    stockFilter,
    sortBy,
    currentPage,
  ]);

  const categoryCounts = useMemo(
    () => ({
      ALL: allProducts.length,
      PHONE: allProducts.filter((p) => p.productType === 'PHONE').length,
      ACCESSORY: allProducts.filter((p) => p.productType === 'ACCESSORY').length,
      COMPONENT: allProducts.filter((p) => p.productType === 'COMPONENT').length,
    }),
    [allProducts]
  );

  const subcategories = useMemo(() => {
    const countMap = new Map<string, number>();
    for (const p of allProducts) {
      if (p.categorySlug) {
        countMap.set(p.categorySlug, (countMap.get(p.categorySlug) || 0) + 1);
      }
    }

    return categories
      .filter((c) => c.parentId !== null && (countMap.get(c.slug) || 0) > 0)
      .filter((c) => {
        if (selectedType === 'ALL') return true;
        const parent = categories.find((r) => r.id === c.parentId);
        const type: ProductType =
          parent?.slug === 'dien-thoai'
            ? 'PHONE'
            : parent?.slug === 'linh-kien'
            ? 'COMPONENT'
            : 'ACCESSORY';
        return type === selectedType;
      })
      .map((c) => ({
        id: c.id,
        name: c.name,
        slug: c.slug,
        count: countMap.get(c.slug) || 0,
      }));
  }, [allProducts, categories, selectedType]);

  const brandsWithCount = useMemo(() => {
    const scoped =
      selectedType === 'ALL'
        ? allProducts
        : allProducts.filter((p) => p.productType === selectedType);
    const countMap = new Map<string, number>();
    for (const p of scoped) {
      countMap.set(p.brandName, (countMap.get(p.brandName) || 0) + 1);
    }

    if (catalogBrands.length > 0) {
      return catalogBrands
        .filter((b) => (countMap.get(b.name) || 0) > 0)
        .map((b) => ({
          name: b.name,
          slug: b.slug,
          count: countMap.get(b.name) || 0,
        }));
    }

    return Array.from(countMap.entries()).map(([name, count]) => ({
      name,
      slug: name.toLowerCase(),
      count,
    }));
  }, [allProducts, catalogBrands, selectedType]);

  const hasActiveFilters =
    selectedType !== 'ALL' ||
    selectedCategorySlug !== 'ALL' ||
    selectedBrand !== 'ALL' ||
    selectedDeviceModelSlug !== 'ALL' ||
    Object.keys(selectedSpecs).length > 0 ||
    stockFilter !== 'ALL' ||
    priceRange !== 'ALL' ||
    sortBy !== 'DEFAULT' ||
    keyword.trim() !== '';

  const topDeals = useMemo(
    () =>
      allProducts
        .filter((p) => getDiscountPercent(p) > 0)
        .sort((a, b) => getDiscountPercent(b) - getDiscountPercent(a))
        .slice(0, 4),
    [allProducts]
  );

  const featuredPhones = useMemo(
    () => allProducts.filter((p) => p.productType === 'PHONE').slice(0, 4),
    [allProducts]
  );

  const featuredAccessories = useMemo(
    () => allProducts.filter((p) => p.productType === 'ACCESSORY').slice(0, 4),
    [allProducts]
  );

  const scrollToCatalog = () => {
    setTimeout(() => {
      catalogSectionRef.current?.scrollIntoView({
        behavior: 'smooth',
        block: 'start',
      });
    }, 60);
  };

  const resetAllFilters = () => {
    setSelectedType('ALL');
    setSelectedCategorySlug('ALL');
    setSelectedBrand('ALL');
    setSelectedSpecs({});
    setSelectedDeviceBrandSlug('ALL');
    setSelectedDeviceModelSlug('ALL');
    setPriceRange('ALL');
    setCustomMinPrice('');
    setCustomMaxPrice('');
    setStockFilter('ALL');
    setSortBy('DEFAULT');
    setKeyword('');
    setDebouncedKeyword('');
    setCurrentPage(1);
    setSearchParams({}, { replace: true });
  };

  if (isLoading && !isLoaded) {
    return <LoadingState message="Đang tải danh mục sản phẩm..." rows={4} />;
  }

  if (catalogError && allProducts.length === 0) {
    return (
      <ErrorState
        message={catalogError}
        onRetry={() => fetchCatalog(true)}
      />
    );
  }

  return (
    <div className="space-y-8">
      {/* Hero Banner & Quick Category Navigation */}
      {!hasActiveFilters && (
        <HeroShowcaseSection
          allProducts={allProducts}
          categories={categories}
          nearestStore={nearestStores[0]}
          locationLabel={locationLabel}
          onSelectType={(type) => {
            setSelectedType(type);
            setSelectedCategorySlug('ALL');
            setSelectedSpecs({});
            setCurrentPage(1);
            scrollToCatalog();
          }}
          onSelectCategory={(slug, type) => {
            setSelectedType(type);
            setSelectedCategorySlug(slug);
            setSelectedSpecs({});
            setCurrentPage(1);
            scrollToCatalog();
          }}
        />
      )}

      {/* Chiến dịch Giờ vàng Flash Sale trực tiếp từ hệ thống (CN 40) */}
      {!hasActiveFilters && <FlashSaleBannerSection />}

      {/* Curated Highlights when browsing landing page */}
      {!hasActiveFilters && topDeals.length > 0 && (
        <section className="space-y-4">
          <div className="flex items-center justify-between">
            <h2 className="m-0 text-title font-bold text-fg inline-flex items-center gap-2">
              <Flame className="w-5 h-5 text-danger" />
              <span>Ưu đãi giảm sâu hôm nay</span>
            </h2>
            <button
              type="button"
              onClick={() => {
                setSortBy('DISCOUNT_DESC');
                scrollToCatalog();
              }}
              className="text-caption font-semibold text-accent-strong hover:underline cursor-pointer"
            >
              Xem tất cả ưu đãi
            </button>
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
            {topDeals.map((product) => (
              <ProductCard key={product.id} product={product} />
            ))}
          </div>
        </section>
      )}

      {!hasActiveFilters && featuredPhones.length > 0 && (
        <section className="space-y-4">
          <div className="flex items-center justify-between">
            <h2 className="m-0 text-title font-bold text-fg inline-flex items-center gap-2">
              <Smartphone className="w-5 h-5 text-accent-strong" />
              <span>Điện thoại nổi bật</span>
            </h2>
            <button
              type="button"
              onClick={() => {
                setSelectedType('PHONE');
                scrollToCatalog();
              }}
              className="text-caption font-semibold text-accent-strong hover:underline cursor-pointer"
            >
              Xem toàn bộ điện thoại
            </button>
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
            {featuredPhones.map((product) => (
              <ProductCard key={product.id} product={product} />
            ))}
          </div>
        </section>
      )}

      {!hasActiveFilters && featuredAccessories.length > 0 && (
        <section className="space-y-4">
          <div className="flex items-center justify-between">
            <h2 className="m-0 text-title font-bold text-fg inline-flex items-center gap-2">
              <Headphones className="w-5 h-5 text-info" />
              <span>Phụ kiện bán chạy</span>
            </h2>
            <button
              type="button"
              onClick={() => {
                setSelectedType('ACCESSORY');
                scrollToCatalog();
              }}
              className="text-caption font-semibold text-accent-strong hover:underline cursor-pointer"
            >
              Xem toàn bộ phụ kiện
            </button>
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
            {featuredAccessories.map((product) => (
              <ProductCard key={product.id} product={product} />
            ))}
          </div>
        </section>
      )}

      {/* Full Filterable Catalog powered by PostgreSQL */}
      <section ref={catalogSectionRef} className="space-y-5 scroll-mt-24">
        <div className="flex items-center justify-between">
          <h2 className="m-0 text-title font-bold text-fg">
            Danh sách sản phẩm
          </h2>
        </div>

        <ProductFilterBar
          selectedType={selectedType}
          onSelectType={(type) => {
            setSelectedType(type);
            setSelectedCategorySlug('ALL');
            setSelectedBrand('ALL');
            setSelectedSpecs({});
            setCurrentPage(1);
          }}
          categoryCounts={categoryCounts}
          subcategories={subcategories}
          selectedCategorySlug={selectedCategorySlug}
          onSelectCategory={(slug) => {
            setSelectedCategorySlug((prev) => (prev === slug ? 'ALL' : slug));
            setSelectedSpecs({});
            setCurrentPage(1);
          }}
          brands={brandsWithCount}
          selectedBrand={selectedBrand}
          onSelectBrand={(brand) => {
            setSelectedBrand((prev) => (prev === brand ? 'ALL' : brand));
            setCurrentPage(1);
          }}
          specTemplate={activeSpecTemplate}
          selectedSpecs={selectedSpecs}
          onToggleSpec={(key, value) => {
            setSelectedSpecs((prev) => {
              const next = { ...prev };
              if (next[key] === value) {
                delete next[key];
              } else {
                next[key] = value;
              }
              return next;
            });
            setCurrentPage(1);
          }}
          deviceModels={deviceModels}
          selectedDeviceBrandSlug={selectedDeviceBrandSlug}
          onSelectDeviceBrandSlug={(slug) => setSelectedDeviceBrandSlug(slug)}
          selectedDeviceModelSlug={selectedDeviceModelSlug}
          onSelectDeviceModelSlug={(slug) => {
            setSelectedDeviceModelSlug(slug);
            if (slug !== 'ALL' && selectedType === 'PHONE') {
              setSelectedType('ACCESSORY');
            }
            setCurrentPage(1);
          }}
          priceRange={priceRange}
          onPriceRangeChange={(range) => {
            setPriceRange(range);
            setCurrentPage(1);
          }}
          customMinPrice={customMinPrice}
          customMaxPrice={customMaxPrice}
          onCustomMinPriceChange={(val) => {
            setCustomMinPrice(val);
            setCurrentPage(1);
          }}
          onCustomMaxPriceChange={(val) => {
            setCustomMaxPrice(val);
            setCurrentPage(1);
          }}
          stockFilter={stockFilter}
          onStockFilterChange={(stock) => {
            setStockFilter(stock);
            setCurrentPage(1);
          }}
          sortBy={sortBy}
          onSortChange={(sort) => {
            setSortBy(sort);
            setCurrentPage(1);
          }}
          keyword={keyword}
          onKeywordChange={(val) => {
            setKeyword(val);
            setCurrentPage(1);
          }}
          hasActiveFilters={hasActiveFilters}
          onClearAll={resetAllFilters}
          totalFilteredCount={totalFilteredElements}
          isFetchingPage={isFetchingPage}
        />

        {!isFetchingPage && pagedProducts.length === 0 ? (
          <EmptyState
            title="Không tìm thấy sản phẩm phù hợp"
            description="Hãy thử thay đổi thông số kỹ thuật, dòng máy tương thích, mức giá hoặc từ khóa tìm kiếm để xem thêm sản phẩm khác."
            action={
              <Button variant="primary" onClick={resetAllFilters}>
                Xem tất cả sản phẩm
              </Button>
            }
          />
        ) : (
          <>
            <div
              className={`grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 lg:grid-cols-4 gap-4 transition-opacity ${
                isFetchingPage ? 'opacity-65' : 'opacity-100'
              }`}
            >
              {pagedProducts.map((product) => (
                <ProductCard key={product.id} product={product} />
              ))}
            </div>

            <Pagination
              currentPage={Math.min(currentPage, totalPages)}
              totalPages={totalPages}
              totalItems={totalFilteredElements}
              pageSize={PAGE_SIZE}
              onPageChange={(p) => {
                setCurrentPage(p);
                scrollToCatalog();
              }}
            />
          </>
        )}
      </section>
    </div>
  );
};
