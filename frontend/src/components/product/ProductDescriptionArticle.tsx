import React, { useMemo, useState } from 'react';
import { ChevronDown, ChevronUp, FileText, Info } from 'lucide-react';
import { ProductSku } from '@/types/models';
import { formatVariantBadges } from '@/utils/variantAttributes';

export interface ProductDescriptionArticleProps {
  productName: string;
  description?: string | null;
  selectedSku?: ProductSku | null;
  warrantyMonths?: number;
}

type ArticleBlock =
  | { type: 'heading'; text: string }
  | { type: 'paragraph'; text: string }
  | { type: 'list'; items: string[] }
  | { type: 'callout'; text: string }
  | { type: 'image'; alt: string; url: string };

function parseDescriptionBlocks(raw: string): ArticleBlock[] {
  const blocks: ArticleBlock[] = [];
  const lines = raw.replace(/\r\n/g, '\n').split('\n');
  let listBuffer: string[] = [];
  let paraBuffer: string[] = [];

  const flushList = () => {
    if (listBuffer.length > 0) {
      blocks.push({ type: 'list', items: [...listBuffer] });
      listBuffer = [];
    }
  };

  const flushPara = () => {
    if (paraBuffer.length > 0) {
      blocks.push({ type: 'paragraph', text: paraBuffer.join(' ') });
      paraBuffer = [];
    }
  };

  for (const rawLine of lines) {
    const line = rawLine.trim();
    if (!line) {
      flushList();
      flushPara();
      continue;
    }

    // Markdown image ![alt](url)
    const imgMatch = line.match(/^!\[(.*?)\]\((.*?)\)$/);
    if (imgMatch && imgMatch[2]) {
      flushList();
      flushPara();
      blocks.push({
        type: 'image',
        alt: imgMatch[1].trim(),
        url: imgMatch[2].trim(),
      });
      continue;
    }

    // Markdown heading ## or ###
    const headingMatch = line.match(/^#{1,4}\s+(.*)$/);
    if (headingMatch) {
      flushList();
      flushPara();
      blocks.push({ type: 'heading', text: headingMatch[1].trim() });
      continue;
    }

    // Callout > ...
    if (line.startsWith('> ')) {
      flushList();
      flushPara();
      blocks.push({ type: 'callout', text: line.slice(2).trim() });
      continue;
    }

    // Bullet item - or * or •
    const bulletMatch = line.match(/^[-*•]\s+(.*)$/);
    if (bulletMatch) {
      flushPara();
      listBuffer.push(bulletMatch[1].trim());
      continue;
    }

    flushList();
    paraBuffer.push(line);
  }

  flushList();
  flushPara();
  return blocks;
}

function renderInlineEmphasis(text: string): React.ReactNode {
  const parts = text.split(/(\*\*.*?\*\*)/g);
  return parts.map((part, idx) => {
    if (part.startsWith('**') && part.endsWith('**') && part.length > 4) {
      return (
        <strong key={idx} className="text-fg font-semibold">
          {part.slice(2, -2)}
        </strong>
      );
    }
    return <React.Fragment key={idx}>{part}</React.Fragment>;
  });
}

const ArticleIllustration: React.FC<{ url: string; alt: string }> = ({
  url,
  alt,
}) => {
  const [hidden, setHidden] = useState(false);
  if (hidden || !url) return null;

  return (
    <figure className="my-4 rounded-2xl border border-line bg-muted/25 p-4 flex flex-col items-center gap-2.5 overflow-hidden">
      <img
        src={url}
        alt={alt}
        loading="lazy"
        onError={() => setHidden(true)}
        className="max-h-80 max-w-full object-contain rounded-xl"
      />
      {alt && (
        <figcaption className="text-[12px] text-fg-subtle text-center italic">
          {alt}
        </figcaption>
      )}
    </figure>
  );
};

export const ProductDescriptionArticle: React.FC<
  ProductDescriptionArticleProps
> = ({ productName, description, selectedSku, warrantyMonths }) => {
  const [expanded, setExpanded] = useState(false);

  const cleanDesc = description?.trim() || '';
  const blocks = useMemo(
    () => (cleanDesc ? parseDescriptionBlocks(cleanDesc) : []),
    [cleanDesc]
  );

  if (blocks.length === 0) return null;

  const isLongContent = cleanDesc.length > 750 || blocks.length > 5;
  const variantBadges = formatVariantBadges(selectedSku?.variantAttributes);

  return (
    <section className="rounded-3xl border border-line bg-container p-5 sm:p-6 space-y-4 shadow-sm">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-line">
        <h2 className="m-0 text-section font-bold text-fg flex items-center gap-2">
          <FileText className="w-5 h-5 text-accent-strong shrink-0" />
          <span>Mô tả sản phẩm</span>
        </h2>
        <span className="text-caption text-fg-muted truncate max-w-xs">
          {productName}
        </span>
      </div>

      {/* Dynamic Active Variant Strip */}
      {selectedSku && (
        <div className="p-3.5 rounded-2xl bg-muted/45 border border-line flex flex-wrap items-center justify-between gap-2 text-caption">
          <div className="flex flex-wrap items-center gap-1.5">
            <span className="text-fg-muted">Cấu hình đang xem:</span>
            <strong className="text-fg">{selectedSku.name}</strong>
            {variantBadges.map((b) => (
              <span
                key={b.canonicalKey}
                className="px-2 py-0.5 rounded-md bg-container border border-line text-[11px] text-fg"
              >
                {b.label}: <strong>{b.value}</strong>
              </span>
            ))}
          </div>
          {warrantyMonths !== undefined && warrantyMonths > 0 && (
            <span className="text-[11.5px] font-medium text-fg-muted">
              Bảo hành tiêu chuẩn: <strong className="text-fg">{warrantyMonths} tháng</strong>
            </span>
          )}
        </div>
      )}

      {/* Collapsible Article Body */}
      <div className="relative">
        <div
          className={`space-y-4 transition-all ${
            isLongContent && !expanded
              ? 'max-h-[460px] overflow-hidden'
              : 'max-h-none'
          }`}
        >
          {blocks.map((block, idx) => {
            if (block.type === 'heading') {
              return (
                <h3
                  key={idx}
                  className="m-0 pt-2 first:pt-0 text-subsection font-bold text-fg flex items-center gap-2"
                >
                  <span className="w-1 h-5 rounded-full bg-accent-strong shrink-0" />
                  <span>{block.text}</span>
                </h3>
              );
            }

            if (block.type === 'paragraph') {
              return (
                <p
                  key={idx}
                  className="m-0 text-meta text-fg-muted leading-relaxed"
                >
                  {renderInlineEmphasis(block.text)}
                </p>
              );
            }

            if (block.type === 'list') {
              return (
                <ul
                  key={idx}
                  className="m-0 pl-5 space-y-1.5 text-meta text-fg-muted leading-relaxed list-disc"
                >
                  {block.items.map((it, liIdx) => (
                    <li key={liIdx}>{renderInlineEmphasis(it)}</li>
                  ))}
                </ul>
              );
            }

            if (block.type === 'callout') {
              return (
                <div
                  key={idx}
                  className="p-3.5 rounded-2xl border border-line bg-muted/40 flex items-start gap-2.5 text-caption text-fg-muted leading-relaxed"
                >
                  <Info className="w-4 h-4 text-accent-strong shrink-0 mt-0.5" />
                  <div>{renderInlineEmphasis(block.text)}</div>
                </div>
              );
            }

            if (block.type === 'image') {
              return (
                <ArticleIllustration
                  key={idx}
                  url={block.url}
                  alt={block.alt}
                />
              );
            }

            return null;
          })}
        </div>

        {isLongContent && !expanded && (
          <div className="pointer-events-none absolute inset-x-0 bottom-0 h-28 bg-gradient-to-t from-container via-container/90 to-transparent" />
        )}
      </div>

      {isLongContent && (
        <div className="pt-1 flex justify-center">
          <button
            type="button"
            onClick={() => setExpanded((prev) => !prev)}
            className="inline-flex items-center gap-1.5 h-10 px-5 rounded-xl border border-line-strong bg-muted/50 hover:bg-hover text-caption font-bold text-fg transition-colors cursor-pointer"
          >
            {expanded ? (
              <>
                <span>Thu gọn nội dung</span>
                <ChevronUp className="w-4 h-4" />
              </>
            ) : (
              <>
                <span>Xem thêm chi tiết sản phẩm</span>
                <ChevronDown className="w-4 h-4" />
              </>
            )}
          </button>
        </div>
      )}
    </section>
  );
};
