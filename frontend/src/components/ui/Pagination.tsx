import React from 'react';
import { ChevronLeft, ChevronRight } from 'lucide-react';

export interface PaginationProps {
  currentPage: number;
  totalPages: number;
  totalItems?: number;
  pageSize?: number;
  onPageChange: (page: number) => void;
}

export const Pagination: React.FC<PaginationProps> = ({
  currentPage,
  totalPages,
  totalItems,
  pageSize,
  onPageChange,
}) => {
  if (totalPages <= 1) return null;

  const safePage = Math.max(1, Math.min(totalPages, currentPage));
  const pages: number[] = [];
  const start = Math.max(1, safePage - 2);
  const end = Math.min(totalPages, safePage + 2);
  for (let p = start; p <= end; p++) {
    pages.push(p);
  }

  return (
    <div className="pt-3 flex flex-col sm:flex-row items-center justify-between gap-3 text-caption">
      {totalItems !== undefined && pageSize !== undefined ? (
        <div className="text-fg-muted mono">
          Hiển thị {(safePage - 1) * pageSize + 1}–
          {Math.min(safePage * pageSize, totalItems)} trong tổng số{' '}
          <strong className="text-fg">{totalItems}</strong> mục
        </div>
      ) : (
        <div className="text-fg-muted mono">
          Trang {safePage} / {totalPages}
        </div>
      )}

      <div className="flex items-center gap-1.5 flex-wrap justify-center">
        <button
          type="button"
          disabled={safePage <= 1}
          onClick={() => onPageChange(safePage - 1)}
          className="inline-flex items-center gap-1 h-9 px-3 rounded-xl border border-line bg-container hover:bg-hover disabled:opacity-40 disabled:cursor-not-allowed font-semibold text-fg transition-colors cursor-pointer"
        >
          <ChevronLeft className="w-4 h-4" />
          <span>Trước</span>
        </button>

        {start > 1 && (
          <>
            <button
              type="button"
              onClick={() => onPageChange(1)}
              className="mono w-9 h-9 rounded-xl border border-line bg-container hover:bg-hover font-bold text-fg-muted cursor-pointer"
            >
              1
            </button>
            {start > 2 && <span className="px-1 text-fg-subtle">…</span>}
          </>
        )}

        {pages.map((p) => (
          <button
            key={p}
            type="button"
            onClick={() => onPageChange(p)}
            className={`mono w-9 h-9 rounded-xl border font-bold transition-all cursor-pointer ${
              p === safePage
                ? 'bg-primary text-on-primary border-primary shadow-sm'
                : 'bg-container border-line text-fg-muted hover:text-fg hover:bg-hover'
            }`}
          >
            {p}
          </button>
        ))}

        {end < totalPages && (
          <>
            {end < totalPages - 1 && (
              <span className="px-1 text-fg-subtle">…</span>
            )}
            <button
              type="button"
              onClick={() => onPageChange(totalPages)}
              className="mono w-9 h-9 rounded-xl border border-line bg-container hover:bg-hover font-bold text-fg-muted cursor-pointer"
            >
              {totalPages}
            </button>
          </>
        )}

        <button
          type="button"
          disabled={safePage >= totalPages}
          onClick={() => onPageChange(safePage + 1)}
          className="inline-flex items-center gap-1 h-9 px-3 rounded-xl border border-line bg-container hover:bg-hover disabled:opacity-40 disabled:cursor-not-allowed font-semibold text-fg transition-colors cursor-pointer"
        >
          <span>Sau</span>
          <ChevronRight className="w-4 h-4" />
        </button>
      </div>
    </div>
  );
};
