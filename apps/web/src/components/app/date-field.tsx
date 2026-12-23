'use client';

import { CalendarDays } from 'lucide-react';
import { useState } from 'react';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { formatShortDate } from '@/lib/case-display';
import { cn } from '@/lib/utils';

type DateFieldProps = Omit<React.ComponentProps<typeof Input>, 'type' | 'defaultValue' | 'value'> & {
  label: string;
  name: string;
  defaultValue?: string;
};

/**
 * The device's own date picker under text we draw ourselves. Browsers show an empty date as "mm/dd/yyyy" or, on
 * iPhones, as nothing at all. While the field has focus the native text shows, so a date can still be typed.
 */
export function DateField({ label, name, defaultValue = '', ...props }: DateFieldProps) {
  const [value, setValue] = useState(defaultValue);
  return (
    <div className="grid content-start gap-1.5">
      <Label htmlFor={name}>{label}</Label>
      <div className="relative">
        <Input
          id={name}
          name={name}
          type="date"
          defaultValue={defaultValue}
          onChange={(e) => setValue(e.target.value)}
          onClick={(e) => {
            try {
              e.currentTarget.showPicker();
            } catch {
              // No picker to open from script here; the field itself still works.
            }
          }}
          className="date-field peer cursor-pointer appearance-none pr-11 text-left"
          {...props}
        />
        <span
          aria-hidden
          className={cn(
            'pointer-events-none absolute inset-y-0 left-3.5 flex items-center text-base peer-focus:hidden md:text-sm',
            !value && 'text-text-subtle',
          )}
        >
          {value ? formatShortDate(value) : 'Select a date'}
        </span>
        <CalendarDays
          aria-hidden
          className="pointer-events-none absolute right-3.5 top-1/2 size-4 -translate-y-1/2 text-text-secondary"
        />
      </div>
    </div>
  );
}
