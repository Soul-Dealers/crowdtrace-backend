'use client';

import { useRef, useState } from 'react';
import { Input } from '@/components/ui/input';

const LENGTH = 6;

/** Emailed 6-digit code, one box per digit. Submits as a single form value under `name`. */
export function CodeField({ label, name }: { label: string; name: string }) {
  const [digits, setDigits] = useState<string[]>(Array(LENGTH).fill(''));
  const boxes = useRef<(HTMLInputElement | null)[]>([]);

  // Typing one digit, pasting the whole code and the phone's code suggestion all arrive here.
  function enter(at: number, text: string) {
    const typed = text.replace(/\D/g, '');
    if (!typed && text) return;
    const start = typed.length >= LENGTH ? 0 : at;
    const next = [...digits];
    if (!typed) next[at] = '';
    [...typed].slice(0, LENGTH - start).forEach((d, i) => (next[start + i] = d));
    setDigits(next);
    if (typed) boxes.current[Math.min(start + typed.length, LENGTH - 1)]?.focus();
  }

  function onKeyDown(at: number, e: React.KeyboardEvent<HTMLInputElement>) {
    if (e.key === 'Backspace' && !digits[at] && at > 0) {
      e.preventDefault();
      enter(at - 1, '');
      boxes.current[at - 1]?.focus();
    } else if (e.key === 'ArrowLeft' && at > 0) {
      e.preventDefault();
      boxes.current[at - 1]?.focus();
    } else if (e.key === 'ArrowRight' && at < LENGTH - 1) {
      e.preventDefault();
      boxes.current[at + 1]?.focus();
    }
  }

  return (
    <fieldset className="grid min-w-0 gap-1.5">
      <legend className="mb-1.5 text-sm font-medium leading-none">{label}</legend>
      <div className="flex gap-2">
        {digits.map((digit, i) => (
          <Input
            key={i}
            ref={(el) => {
              boxes.current[i] = el;
            }}
            aria-label={`Digit ${i + 1} of ${LENGTH}`}
            className="h-12 min-w-0 flex-1 px-0 text-center font-mono text-lg md:text-lg"
            inputMode="numeric"
            autoComplete={i === 0 ? 'one-time-code' : 'off'}
            required
            value={digit}
            onFocus={(e) => e.currentTarget.select()}
            onKeyDown={(e) => onKeyDown(i, e)}
            onPaste={(e) => {
              e.preventDefault();
              enter(i, e.clipboardData.getData('text'));
            }}
            onChange={(e) => {
              const text = e.target.value;
              // A second digit typed into a filled box replaces the first.
              enter(i, text.length === 2 && digit ? text.replace(digit, '') : text);
            }}
          />
        ))}
      </div>
      <input type="hidden" name={name} value={digits.join('')} />
    </fieldset>
  );
}
