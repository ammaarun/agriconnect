import { useId, useState } from 'react';

export default function FormField({
  label,
  name,
  type = 'text',
  value,
  onChange,
  onBlur,
  hint,
  error,
  required = false,
  autoComplete,
  placeholder,
  min,
  max,
  step,
  pattern,
  maxLength,
  disabled = false,
  as = 'input',
  children,
}) {
  const autoId = useId();
  const fieldId = `field-${name}-${autoId}`;
  const hintId = hint ? `${fieldId}-hint` : undefined;
  const errorId = error ? `${fieldId}-error` : undefined;
  const describedBy = [hintId, errorId].filter(Boolean).join(' ') || undefined;

  const [touched, setTouched] = useState(false);
  const [showPassword, setShowPassword] = useState(false);

  const isPassword = type === 'password';
  const inputType = isPassword ? (showPassword ? 'text' : 'password') : type;
  const invalidClass = error || (touched && required && !String(value ?? '').trim()) ? 'user-invalid-fallback' : '';

  const handleBlur = (e) => {
    setTouched(true);
    if (onBlur) onBlur(e);
  };

  return (
    <div className="form-field">
      <label className="form-label" htmlFor={fieldId}>
        {label} {required && <span aria-hidden="true">*</span>}
      </label>

      {hint && (
        <span className="form-hint" id={hintId}>
          {hint}
        </span>
      )}

      {as === 'textarea' ? (
        <textarea
          id={fieldId}
          name={name}
          className={`form-textarea ${invalidClass}`}
          value={value}
          onChange={onChange}
          onBlur={handleBlur}
          required={required}
          placeholder={placeholder}
          maxLength={maxLength}
          disabled={disabled}
          aria-invalid={error ? 'true' : undefined}
          aria-describedby={describedBy}
        />
      ) : as === 'select' ? (
        <select
          id={fieldId}
          name={name}
          className={`form-select ${invalidClass}`}
          value={value}
          onChange={onChange}
          onBlur={handleBlur}
          required={required}
          disabled={disabled}
          aria-invalid={error ? 'true' : undefined}
          aria-describedby={describedBy}
        >
          {children}
        </select>
      ) : (
        <div className="input-wrap">
          <input
            id={fieldId}
            name={name}
            type={inputType}
            className={`form-input ${isPassword ? 'input-with-toggle' : ''} ${invalidClass}`}
            value={value}
            onChange={onChange}
            onBlur={handleBlur}
            required={required}
            autoComplete={autoComplete}
            placeholder={placeholder}
            min={min}
            max={max}
            step={step}
            pattern={pattern}
            maxLength={maxLength}
            disabled={disabled}
            aria-invalid={error ? 'true' : undefined}
            aria-describedby={describedBy}
          />
          {isPassword && (
            <button
              type="button"
              className="password-toggle-btn"
              aria-pressed={showPassword}
              aria-label={showPassword ? `Hide ${label}` : `Show ${label}`}
              onClick={() => setShowPassword((prev) => !prev)}
            >
              {showPassword ? 'Hide' : 'Show'}
            </button>
          )}
        </div>
      )}

      {error && (
        <span className="field-error" id={errorId} role="alert">
          {error}
        </span>
      )}
    </div>
  );
}
