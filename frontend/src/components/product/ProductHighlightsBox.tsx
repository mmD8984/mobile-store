import React from 'react';
import { CheckCircle2, Sparkles } from 'lucide-react';
import { ProductSku } from '@/types/models';
import { formatVariantBadges } from '@/utils/variantAttributes';

export interface ProductHighlightsBoxProps {
  highlights?: string[];
  selectedSku?: ProductSku | null;
}

function renderFormattedHighlight(text: string): React.ReactNode {
  const colonIdx = text.indexOf(':');
  if (colonIdx > 2 && colonIdx < 75) {
    const lead = text.slice(0, colonIdx + 1);
    const rest = text.slice(colonIdx + 1);
    return (
      <>
        <strong className="text-fg font-semibold">{lead}</strong>
        <span>{rest}</span>
      </>
    );
  }
  return text;
}

export const ProductHighlightsBox: React.FC<ProductHighlightsBoxProps> = ({
  highlights = [],
  selectedSku,
}) => {
  const cleanItems = highlights.map((h) => h?.trim()).filter(Boolean);
  if (cleanItems.length === 0) return null;

  const variantBadges = formatVariantBadges(selectedSku?.variantAttributes);

  return (
    <section className="rounded-3xl border border-accent-strong/25 bg-accent-tint/35 p-5 sm:p-6 space-y-4 shadow-sm">
      <div className="flex flex-wrap items-center justify-between gap-2 pb-2.5 border-b border-accent-strong/15">
        <h2 className="m-0 text-section font-bold text-fg flex items-center gap-2">
          <span className="w-8 h-8 rounded-xl bg-accent-strong/15 text-accent-strong flex items-center justify-center shrink-0">
            <Sparkles className="w-4 h-4" />
          </span>
          <span>Đặc điểm nổi bật</span>
        </h2>

        {selectedSku && variantBadges.length > 0 && (
          <div className="flex flex-wrap items-center gap-1.5 text-[11.5px]">
            <span className="text-fg-muted">Phiên bản đang chọn:</span>
            {variantBadges.map((b) => (
              <span
                key={b.canonicalKey}
                className="px-2.5 py-0.5 rounded-lg bg-container border border-line font-semibold text-fg"
              >
                {b.value}
              </span>
            ))}
          </div>
        )}
      </div>

      <ul className="m-0 p-0 list-none space-y-2.5">
        {cleanItems.map((item, idx) => (
          <li
            key={idx}
            className="flex items-start gap-2.5 text-meta text-fg-muted leading-relaxed"
          >
            <CheckCircle2 className="w-4 h-4 text-accent-strong shrink-0 mt-1" />
            <span>{renderFormattedHighlight(item)}</span>
          </li>
        ))}
      </ul>
    </section>
  );
};
