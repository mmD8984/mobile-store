import React, { useEffect, useMemo, useRef, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { AnimatePresence, motion } from 'framer-motion';
import { Search, X } from 'lucide-react';
import { useCatalogStore } from '@/store/useCatalogStore';
import { formatCurrencyVnd, getProductTypeLabel } from '@/utils/formatters';

export interface SearchBarProps {
  variant?: 'desktop' | 'mobile';
  onAfterSubmit?: () => void;
}

export const SearchBar: React.FC<SearchBarProps> = ({
  variant = 'desktop',
  onAfterSubmit,
}) => {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const catalogProducts = useCatalogStore((s) => s.products);

  const [query, setQuery] = useState(searchParams.get('q') || '');
  const [isOpen, setIsOpen] = useState(false);
  const [highlightedIdx, setHighlightedIdx] = useState(-1);
  const containerRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    setQuery(searchParams.get('q') || '');
  }, [searchParams]);

  useEffect(() => {
    const handleOutside = (e: MouseEvent) => {
      if (
        containerRef.current &&
        !containerRef.current.contains(e.target as Node)
      ) {
        setIsOpen(false);
        setHighlightedIdx(-1);
      }
    };
    document.addEventListener('mousedown', handleOutside);
    return () => document.removeEventListener('mousedown', handleOutside);
  }, []);

  const suggestions = useMemo(() => {
    const kw = query.trim().toLowerCase();
    if (!kw) return catalogProducts.slice(0, 5);
    return catalogProducts
      .filter(
        (p) =>
          p.name.toLowerCase().includes(kw) ||
          p.brandName.toLowerCase().includes(kw) ||
          p.categoryName.toLowerCase().includes(kw) ||
          p.skus.some((s) => s.skuCode.toLowerCase().includes(kw))
      )
      .slice(0, 6);
  }, [query, catalogProducts]);

  const submitSearch = (text: string) => {
    setIsOpen(false);
    setHighlightedIdx(-1);
    const trimmed = text.trim();
    if (trimmed) {
      navigate(`/?q=${encodeURIComponent(trimmed)}`);
    } else {
      navigate('/');
    }
    onAfterSubmit?.();
  };

  const handleFormSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (highlightedIdx >= 0 && suggestions[highlightedIdx]) {
      const target = suggestions[highlightedIdx];
      setIsOpen(false);
      setHighlightedIdx(-1);
      navigate(`/products/${target.slug}`);
      onAfterSubmit?.();
      return;
    }
    submitSearch(query);
  };

  const handleKeyDown = (e: React.KeyboardEvent<HTMLInputElement>) => {
    if (e.key === 'Escape') {
      setIsOpen(false);
      setHighlightedIdx(-1);
      inputRef.current?.blur();
      return;
    }
    if (!isOpen || suggestions.length === 0) return;

    if (e.key === 'ArrowDown') {
      e.preventDefault();
      setHighlightedIdx((prev) =>
        prev < suggestions.length - 1 ? prev + 1 : 0
      );
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      setHighlightedIdx((prev) =>
        prev > 0 ? prev - 1 : suggestions.length - 1
      );
    }
  };

  const isMobile = variant === 'mobile';

  return (
    <div
      ref={containerRef}
      className={`relative ${
        isMobile ? 'w-full' : 'flex-1 max-w-2xl mx-2 lg:mx-6'
      }`}
    >
      <form
        onSubmit={handleFormSubmit}
        role="search"
        aria-label="Tìm kiếm sản phẩm"
        className="relative flex items-center"
      >
        <Search className="w-4 h-4 text-fg-muted absolute left-3.5 pointer-events-none" />
        <input
          ref={inputRef}
          type="search"
          value={query}
          onFocus={() => setIsOpen(true)}
          onChange={(e) => {
            setQuery(e.target.value);
            setIsOpen(true);
            setHighlightedIdx(-1);
          }}
          onKeyDown={handleKeyDown}
          placeholder={
            isMobile
              ? 'Bạn cần tìm điện thoại, phụ kiện gì?'
              : 'Tìm điện thoại, tai nghe, củ sạc nhanh, pin thay thế...'
          }
          aria-expanded={isOpen}
          aria-controls={`search-suggestions-${variant}`}
          aria-autocomplete="list"
          className={`w-full pl-10 ${
            query ? 'pr-24 sm:pr-28' : 'pr-20 sm:pr-24'
          } ${
            isMobile ? 'h-10 rounded-xl' : 'h-11 rounded-2xl'
          } border border-line-strong bg-muted/55 hover:bg-muted/80 focus:bg-container focus:border-accent-strong focus:ring-2 focus:ring-accent-strong/20 text-caption sm:text-meta text-fg placeholder:text-fg-subtle outline-none transition-all`}
        />

        {query && (
          <button
            type="button"
            onClick={() => {
              setQuery('');
              setHighlightedIdx(-1);
              inputRef.current?.focus();
              if (searchParams.get('q')) {
                navigate('/');
              }
            }}
            aria-label="Xóa từ khóa tìm kiếm"
            className="absolute right-[72px] sm:right-[86px] w-6 h-6 rounded-full hover:bg-hover flex items-center justify-center text-fg-subtle hover:text-fg transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent-strong"
          >
            <X className="w-3.5 h-3.5" />
          </button>
        )}

        <button
          type="submit"
          className={`absolute right-1.5 ${
            isMobile ? 'h-7 px-3 rounded-lg text-[12px]' : 'h-8 px-3.5 rounded-xl text-caption'
          } bg-primary hover:bg-primary-hover text-on-primary font-semibold transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent-strong`}
        >
          Tìm kiếm
        </button>
      </form>

      {/* Bảng gợi ý sản phẩm tức thời */}
      <AnimatePresence>
        {isOpen && catalogProducts.length > 0 && (
          <motion.div
            id={`search-suggestions-${variant}`}
            role="listbox"
            initial={{ opacity: 0, y: 6 }}
            animate={{ opacity: 1, y: 0 }}
            exit={{ opacity: 0, y: 4 }}
            transition={{ duration: 0.16, ease: [0.16, 1, 0.3, 1] }}
            className="absolute left-0 right-0 top-[calc(100%+6px)] rounded-2xl border border-line bg-container shadow-pop p-2 z-50 max-h-[380px] overflow-y-auto"
          >
            <div className="flex items-center justify-between px-2.5 py-1.5 text-[11px] font-bold uppercase tracking-wider text-fg-subtle">
              <span>
                {query.trim()
                  ? `Kết quả gợi ý cho "${query.trim()}"`
                  : 'Sản phẩm nổi bật'}
              </span>
              <span>{suggestions.length} sản phẩm</span>
            </div>

            {suggestions.length === 0 ? (
              <div className="px-3 py-5 text-center text-caption text-fg-muted">
                Không tìm thấy sản phẩm phù hợp với từ khóa{' '}
                <strong className="text-fg">"{query.trim()}"</strong>.
              </div>
            ) : (
              <div className="divide-y divide-line/60">
                {suggestions.map((prod, idx) => {
                  const firstSku = prod.skus[0];
                  const salePrice = firstSku
                    ? firstSku.salePrice
                    : prod.minPrice;
                  const listPrice = firstSku ? firstSku.listPrice : 0;
                  const active = idx === highlightedIdx;

                  return (
                    <Link
                      key={prod.id}
                      role="option"
                      aria-selected={active}
                      to={`/products/${prod.slug}`}
                      onClick={() => {
                        setIsOpen(false);
                        setHighlightedIdx(-1);
                        onAfterSubmit?.();
                      }}
                      className={`flex items-center justify-between gap-3 p-2 rounded-xl no-underline transition-colors ${
                        active ? 'bg-accent-tint/70' : 'hover:bg-hover'
                      }`}
                    >
                      <div className="flex items-center gap-3 min-w-0">
                        <img
                          src={prod.thumbnailUrl}
                          alt={prod.name}
                          loading="lazy"
                          className="w-11 h-11 rounded-xl object-contain bg-muted border border-line p-1 shrink-0"
                        />
                        <div className="min-w-0">
                          <div className="text-caption font-semibold text-fg truncate">
                            {prod.name}
                          </div>
                          <div className="text-[11px] text-fg-muted flex items-center gap-1.5 mt-0.5">
                            <span className="font-medium">{prod.brandName}</span>
                            <span>•</span>
                            <span>{getProductTypeLabel(prod.productType)}</span>
                          </div>
                        </div>
                      </div>

                      <div className="text-right shrink-0">
                        <div className="text-caption font-bold mono text-danger">
                          {formatCurrencyVnd(salePrice)}
                        </div>
                        {listPrice > salePrice && (
                          <div className="text-[11px] mono text-fg-subtle line-through">
                            {formatCurrencyVnd(listPrice)}
                          </div>
                        )}
                      </div>
                    </Link>
                  );
                })}
              </div>
            )}
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  );
};
