'use client';

import { useState } from 'react';
import { FormMessage } from '@/components/app/form';
import { Button } from '@/components/ui/button';
import {
  ACTION_LABEL,
  availableActions,
  confirmText,
  useUserAction,
  type AdminUser,
  type UserAction,
} from '@/lib/admin-users';

/** Role and deactivate buttons for one user, each behind a confirmation. */
export function UserActions({ user, myEmail }: { user: AdminUser; myEmail?: string }) {
  const [pending, setPending] = useState<UserAction>();
  const run = useUserAction();
  const actions = availableActions(user, myEmail);
  // The refetch after a 409 may leave no actions on this row; the message still explains why.
  const error = run.isError && <FormMessage error={run.error.message} />;
  if (actions.length === 0) return error || null;

  if (pending) {
    return (
      <span className="flex flex-wrap items-center justify-end gap-2">
        <span className="text-text-secondary">{confirmText(pending, user.displayName)}</span>
        <Button
          size="sm"
          variant={pending === 'promote' ? 'default' : 'destructive'}
          disabled={run.isPending}
          onClick={() => run.mutate({ action: pending, id: user.id }, { onSettled: () => setPending(undefined) })}
        >
          Confirm
        </Button>
        <Button size="sm" variant="ghost" onClick={() => setPending(undefined)}>
          Cancel
        </Button>
      </span>
    );
  }
  return (
    <span className="flex flex-col items-end gap-1">
      <span className="flex justify-end gap-1.5">
        {actions.map((action) => (
          <Button
            key={action}
            size="sm"
            variant="outline"
            className={action === 'deactivate' ? 'text-destructive' : undefined}
            onClick={() => {
              run.reset();
              setPending(action);
            }}
          >
            {ACTION_LABEL[action]}
          </Button>
        ))}
      </span>
      {error}
    </span>
  );
}
