import React from 'react';

interface ConcentricRippleProps {
  /** Kích thước vòng gợn sóng: sm (nhỏ - icon badge), md (vừa - khung ảnh thẻ), lg (lớn - hero / banner) */
  size?: 'sm' | 'md' | 'lg';
  /** Tông màu đường viền gợn sóng */
  tone?: 'accent' | 'light' | 'danger' | 'info';
  /** Lớp CSS bổ sung cho vùng chứa */
  className?: string;
}

/**
 * Thành phần Vòng gợn sóng lan tỏa đồng tâm (@keyframes auth-ripple)
 * Dùng để tạo điểm nhấn thị giác cho Định vị Radar GPS O2O, Tâm điểm Sản phẩm Flagship & Trạng thái trống.
 */
export const ConcentricRipple: React.FC<ConcentricRippleProps> = ({
  size = 'md',
  tone = 'accent',
  className = '',
}) => {
  const ringSizes =
    size === 'sm'
      ? ['w-16 h-16', 'w-24 h-24', 'w-32 h-32']
      : size === 'lg'
      ? ['w-48 h-48', 'w-72 h-72', 'w-96 h-96']
      : ['w-32 h-32', 'w-48 h-48', 'w-64 h-64'];

  const borderColors =
    tone === 'light'
      ? [
          'border-white/35',
          'border-white/20',
          'border-white/10',
        ]
      : tone === 'danger'
      ? [
          'border-danger/35',
          'border-danger/20',
          'border-line/70',
        ]
      : tone === 'info'
      ? [
          'border-info/35',
          'border-info/20',
          'border-line/70',
        ]
      : [
          'border-accent-strong/35',
          'border-line',
          'border-line/60',
        ];

  return (
    <div
      aria-hidden="true"
      className={`pointer-events-none select-none absolute inset-0 overflow-hidden ${className}`}
    >
      <div
        className={`absolute left-1/2 top-1/2 rounded-full border ${ringSizes[0]} ${borderColors[0]} animate-auth-ripple`}
      />
      <div
        className={`absolute left-1/2 top-1/2 rounded-full border ${ringSizes[1]} ${borderColors[1]} animate-auth-ripple`}
        style={{ animationDelay: '1.6s' }}
      />
      <div
        className={`absolute left-1/2 top-1/2 rounded-full border ${ringSizes[2]} ${borderColors[2]} animate-auth-ripple`}
        style={{ animationDelay: '3.2s' }}
      />
    </div>
  );
};
