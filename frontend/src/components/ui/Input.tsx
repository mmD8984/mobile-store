import React from 'react';

interface FieldWrapperProps {
  label?: string;
  required?: boolean;
  error?: string | null;
  hint?: string;
  className?: string;
  children: React.ReactNode;
}

const FieldWrapper: React.FC<FieldWrapperProps> = ({
  label,
  required,
  error,
  hint,
  className = '',
  children,
}) => (
  <div className={`space-y-1.5 ${className}`}>
    {label && (
      <label className="block text-caption font-semibold text-fg">
        {label}
        {required && <span className="text-danger ml-0.5">*</span>}
      </label>
    )}
    {children}
    {error ? (
      <p className="m-0 text-[11.5px] font-medium text-danger">{error}</p>
    ) : hint ? (
      <p className="m-0 text-[11.5px] text-fg-subtle">{hint}</p>
    ) : null}
  </div>
);

export interface InputProps
  extends React.InputHTMLAttributes<HTMLInputElement> {
  label?: string;
  error?: string | null;
  hint?: string;
  leftIcon?: React.ReactNode;
  rightElement?: React.ReactNode;
  wrapperClassName?: string;
}

export const Input = React.forwardRef<HTMLInputElement, InputProps>(
  (
    {
      label,
      required,
      error,
      hint,
      leftIcon,
      rightElement,
      wrapperClassName = '',
      className = '',
      ...rest
    },
    ref
  ) => {
    return (
      <FieldWrapper
        label={label}
        required={required}
        error={error}
        hint={hint}
        className={wrapperClassName}
      >
        <div className="relative flex items-center">
          {leftIcon && (
            <span className="absolute left-3.5 text-fg-subtle pointer-events-none flex items-center">
              {leftIcon}
            </span>
          )}
          <input
            ref={ref}
            required={required}
            className={`w-full h-10 rounded-xl border ${
              error ? 'border-danger' : 'border-line focus:border-fg'
            } bg-muted/40 focus:bg-container text-caption text-fg outline-none transition-colors ${
              leftIcon ? 'pl-9' : 'px-3.5'
            } ${rightElement ? 'pr-10' : 'pr-3.5'} disabled:opacity-60 ${className}`}
            {...rest}
          />
          {rightElement && (
            <div className="absolute right-2 flex items-center">
              {rightElement}
            </div>
          )}
        </div>
      </FieldWrapper>
    );
  }
);
Input.displayName = 'Input';

export interface SelectProps
  extends React.SelectHTMLAttributes<HTMLSelectElement> {
  label?: string;
  error?: string | null;
  hint?: string;
  wrapperClassName?: string;
}

export const Select: React.FC<SelectProps> = ({
  label,
  required,
  error,
  hint,
  wrapperClassName = '',
  className = '',
  children,
  ...rest
}) => (
  <FieldWrapper
    label={label}
    required={required}
    error={error}
    hint={hint}
    className={wrapperClassName}
  >
    <select
      required={required}
      className={`w-full h-10 px-3.5 rounded-xl border ${
        error ? 'border-danger' : 'border-line focus:border-fg'
      } bg-muted/40 focus:bg-container text-caption font-medium text-fg outline-none transition-colors disabled:opacity-60 cursor-pointer ${className}`}
      {...rest}
    >
      {children}
    </select>
  </FieldWrapper>
);

export interface TextareaProps
  extends React.TextareaHTMLAttributes<HTMLTextAreaElement> {
  label?: string;
  error?: string | null;
  hint?: string;
  wrapperClassName?: string;
}

export const Textarea: React.FC<TextareaProps> = ({
  label,
  required,
  error,
  hint,
  wrapperClassName = '',
  className = '',
  rows = 3,
  ...rest
}) => (
  <FieldWrapper
    label={label}
    required={required}
    error={error}
    hint={hint}
    className={wrapperClassName}
  >
    <textarea
      rows={rows}
      required={required}
      className={`w-full p-3 rounded-xl border ${
        error ? 'border-danger' : 'border-line focus:border-fg'
      } bg-muted/40 focus:bg-container text-caption text-fg outline-none transition-colors ${className}`}
      {...rest}
    />
  </FieldWrapper>
);
