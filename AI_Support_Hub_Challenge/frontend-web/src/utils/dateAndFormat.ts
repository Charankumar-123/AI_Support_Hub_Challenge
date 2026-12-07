import { useEffect, useState } from 'react';

/**
 * Universal UTC ('Z') <-> Local Device Timezone Formatter.
 */
export function formatUtcToLocal(utcIsoString?: string | null): string {
  if (!utcIsoString) {
    return '—';
  }
  const normalized = utcIsoString.endsWith('Z') ? utcIsoString : `${utcIsoString}Z`;
  const date = new Date(normalized);
  if (Number.isNaN(date.getTime())) {
    return utcIsoString;
  }
  return new Intl.DateTimeFormat(undefined, {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(date);
}

export function toUtcIsoString(date: Date = new Date()): string {
  return date.toISOString();
}

export function formatMinorCurrency(
  amountMinor: number,
  currencyCode = 'INR',
  locale?: string
): string {
  const major = amountMinor / 100;
  return new Intl.NumberFormat(locale, {
    style: 'currency',
    currency: currencyCode,
    maximumFractionDigits: 0,
  }).format(major);
}

export function formatPaiseToInr(paise: number): string {
  return formatMinorCurrency(paise, 'INR', 'en-IN');
}

export function formatCredits(credits: number): string {
  const hasDecimals = Math.abs(credits % 1) > 0.0001;
  return new Intl.NumberFormat(undefined, {
    minimumFractionDigits: hasDecimals ? 2 : 0,
    maximumFractionDigits: 2,
  }).format(credits);
}

/**
 * 300ms Debounce Hook to prevent API storming on search/slug inputs.
 */
export function useDebouncedValue<T>(value: T, delayMs = 300): T {
  const [debounced, setDebounced] = useState<T>(value);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setDebounced(value);
    }, delayMs);
    return () => window.clearTimeout(timer);
  }, [value, delayMs]);

  return debounced;
}
