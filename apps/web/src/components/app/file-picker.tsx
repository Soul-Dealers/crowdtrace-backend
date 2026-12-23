'use client';

import { X } from 'lucide-react';
import { useRef, useState } from 'react';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';

const sameFile = (a: File, b: File) =>
  a.name === b.name && a.size === b.size && a.lastModified === b.lastModified;

/**
 * A file field whose choices are listed and can be removed before sending. With `max` above 1, picking again adds
 * to the list; otherwise it replaces the file. The native input always holds the listed files, so `required` and
 * reading the form work as with any other field.
 */
export function FilePicker({ label, name, hint, accept, required, max = 1, disabled }: {
  label: string;
  name: string;
  hint?: string;
  accept: string;
  required?: boolean;
  max?: number;
  /** Set while sending: the files being sent can no longer change. */
  disabled?: boolean;
}) {
  const input = useRef<HTMLInputElement>(null);
  const [files, setFiles] = useState<File[]>([]);
  const [tooMany, setTooMany] = useState(false);

  function keep(next: File[]) {
    const held = new DataTransfer();
    next.slice(0, max).forEach((file) => held.items.add(file));
    input.current!.files = held.files;
    setFiles([...held.files]);
    setTooMany(next.length > max);
  }

  function pick(picked: File[]) {
    if (max === 1) return keep(picked.length ? picked : files);
    keep([...files, ...picked.filter((file) => !files.some((held) => sameFile(held, file)))]);
  }

  return (
    <div className="grid min-w-0 content-start gap-1.5">
      <Label htmlFor={name}>{label}</Label>
      <Input
        ref={input}
        id={name}
        name={name}
        type="file"
        accept={accept}
        multiple={max > 1}
        required={required}
        disabled={disabled}
        aria-describedby={hint ? `${name}-hint` : undefined}
        className="h-auto py-2"
        onChange={(e) => pick([...(e.target.files ?? [])])}
      />
      {hint && <p id={`${name}-hint`} className="text-xs text-text-subtle">{hint}</p>}
      {tooMany && <p role="alert" className="text-xs text-destructive">You can attach at most {max} files.</p>}
      {files.length > 0 && (
        <ul aria-label="Chosen files" className="grid gap-1.5">
          {files.map((file, i) => (
            <li key={`${file.name}-${file.size}-${file.lastModified}`}
              className="flex items-center gap-2 rounded-lg bg-secondary/60 py-1 pl-3 pr-1 text-sm">
              <span className="min-w-0 flex-1 truncate" title={file.name}>{file.name}</span>
              <button type="button" disabled={disabled} aria-label={`Remove ${file.name}`}
                onClick={() => keep(files.filter((_, at) => at !== i))}
                className="grid size-8 shrink-0 place-items-center rounded-md text-text-secondary hover:bg-chip hover:text-foreground disabled:pointer-events-none disabled:opacity-50">
                <X className="size-4" aria-hidden />
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
