import React from 'react';
import { Loader2 } from 'lucide-react';

export type ButtonVariant =
  | 'primary'
  | 'danger'
  | 'secondary'
  | 'outline'
  | 'ghost'
  | 'accent';

export type ButtonSize = 'sm' | 'md' | 'lg';

export interface ButtonProps
  extends React.ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: ButtonVariant;
  size?: ButtonSize;
  isLoading?: boolean;
  leftIcon?: React.ReactNode;
  rightIcon?: React.ReactNode;
  fullWidth?: boolean;
}

const variantClasses: Record<ButtonVariant, string> = {
  primary:
    'bg-primary text-on-primary shadow-button hover:opacity-95 border border-transparent',
  danger:
    'bg-danger text-white shadow-button hover:opacity-95 border border-transparent',
  accent:
    'bg-accent text-on-accent shadow-button hover:opacity-95 border border-transparent font-bold',
  secondary:
    'bg-muted text-fg hover:bg-hover border border-line',
  outline:
    'bg-container text-fg hover:bg-hover border border-line-strong',
  ghost:
    'bg-transparent text-fg-muted hover:text-fg hover:bg-hover border border-transparent',
};

const sizeClasses: Record<ButtonSize, string> = {
  sm: 'h-8 px-3 rounded-xl text-caption gap-1.5',
  md: 'h-10 px-4 rounded-xl text-caption font-semibold gap-2',
  lg: 'h-11 px-5 rounded-2xl text-meta font-semibold gap-2',
};

export const Button: React.FC<ButtonProps> = ({
  variant = 'primary',
  size = 'md',
  isLoading = false,
  leftIcon,
  rightIcon,
  fullWidth = false,
  disabled,
  className = '',
  children,
  type = 'button',
  ...rest
}) => {
  return (
    <button
      type={type}
      disabled={disabled || isLoading}
      className={`inline-flex items-center justify-center font-semibold transition-all cursor-pointer disabled:opacity-45 disabled:cursor-not-allowed shrink-0 ${
        variantClasses[variant]
      } ${sizeClasses[size]} ${fullWidth ? 'w-full' : ''} ${className}`}
      {...rest}
    >
      {isLoading ? (
        <Loader2 className="w-4 h-4 animate-spin shrink-0" />
      ) : (
        leftIcon
      )}
      {children && <span>{children}</span>}
      {!isLoading && rightIcon}
    </button>
  );
};
