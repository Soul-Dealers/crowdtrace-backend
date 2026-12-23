'use client';

import { useLayoutEffect, useRef, useState } from 'react';
import { errorMessage } from '@/lib/api/client';
import { useSession } from '@/lib/auth';
import {
  useCaseComments,
  useDeleteComment,
  usePostComment,
  type Comment,
} from '@/lib/case-comments';
import { timeAgo } from '@/lib/case-display';
import {
  canReport,
  canSubmitReport,
  commentState,
  MAX_REPORT_DETAILS,
  placeholderText,
  REPORT_REASONS,
  type ReportReason,
  useReportComment,
} from '@/lib/comment-reports';
import { cn } from '@/lib/utils';
import { CommentHeader } from './comment-thread';
import { UserAvatar } from './user-avatar';

const action = 'text-sm text-muted-foreground hover:text-foreground disabled:opacity-50';
/** Past this depth replies stop indenting, so deep threads stay readable on a phone. */
const MAX_INDENT = 2;

/** Posts a top-level comment, or a reply when parentCommentId is set. */
export function CommentComposer({
  caseId,
  parentCommentId,
  label,
  placeholder,
  autoFocus,
  avatarSeed,
  hint,
  onPosted,
  onCancel,
}: {
  caseId: number;
  parentCommentId?: number;
  label: string;
  placeholder: string;
  autoFocus?: boolean;
  /** The writer's avatar, shown beside the field. */
  avatarSeed?: string;
  /** A short rule shown left of the buttons. */
  hint?: string;
  onPosted?: () => void;
  onCancel?: () => void;
}) {
  const post = usePostComment(caseId);
  const [draft, setDraft] = useState('');
  const body = draft.trim();
  const id = `composer-${parentCommentId ?? 'root'}`;
  const field = useRef<HTMLTextAreaElement>(null);

  // A one-line pill that grows with what is typed, up to max-h, then scrolls.
  useLayoutEffect(() => {
    const el = field.current;
    if (!el) return;
    el.style.height = 'auto';
    // scrollHeight leaves out the border, which border-box height includes.
    if (draft) el.style.height = `${el.scrollHeight + el.offsetHeight - el.clientHeight}px`;
  }, [draft]);

  function submit(e: React.FormEvent) {
    e.preventDefault();
    if (!body || post.isPending) return;
    // The textarea is read-only while posting, so nothing typed meanwhile can be lost.
    post.mutate(
      { body, parentCommentId },
      {
        onSuccess: () => {
          setDraft('');
          onPosted?.();
        },
      },
    );
  }

  // Field on top, buttons on their own row below, so typing never shifts them sideways.
  return (
    <form onSubmit={submit} className="flex gap-3">
      {avatarSeed && <UserAvatar seed={avatarSeed} size={parentCommentId ? 'sm' : 'md'} />}
      <div className="min-w-0 flex-1 space-y-2">
        <label htmlFor={id} className="sr-only">
          {label}
        </label>
        <textarea
          ref={field}
          id={id}
          rows={1}
          maxLength={2000}
          value={draft}
          autoFocus={autoFocus}
          readOnly={post.isPending}
          onChange={(e) => setDraft(e.target.value)}
          placeholder={placeholder}
          className="block max-h-40 w-full resize-none overflow-y-auto rounded-3xl border border-border bg-black px-4 py-2 text-sm leading-5 placeholder:truncate placeholder:text-text-subtle read-only:opacity-60 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring/25"
        />
        {post.isError && (
          <p role="alert" className="text-sm text-destructive">
            {errorMessage(post.error)}
          </p>
        )}
        <div className="flex items-center gap-3">
          {hint && <p className="min-w-0 flex-1 text-xs text-muted-foreground">{hint}</p>}
          <div className="ml-auto flex shrink-0 items-center gap-3">
            {onCancel && (
              <button type="button" onClick={onCancel} className={action}>
                Cancel
              </button>
            )}
            <button
              type="submit"
              disabled={!body || post.isPending}
              className="rounded-full bg-white px-4 py-1.5 text-sm font-semibold text-black disabled:opacity-50"
            >
              {post.isPending ? 'Posting…' : parentCommentId ? 'Reply' : 'Post'}
            </button>
          </div>
        </div>
      </div>
    </form>
  );
}

function DeleteControl({ caseId, commentId }: { caseId: number; commentId: number }) {
  const remove = useDeleteComment(caseId);
  const [confirming, setConfirming] = useState(false);
  if (!confirming)
    return (
      <button type="button" className={action} onClick={() => setConfirming(true)}>
        Delete
      </button>
    );
  return (
    <span
      role="group"
      aria-label="Confirm delete"
      className="flex flex-wrap items-center gap-3 text-sm"
    >
      <span>Delete this comment? Replies will stay visible.</span>
      <button
        type="button"
        disabled={remove.isPending}
        onClick={() => remove.mutate(commentId)}
        className="font-medium text-destructive hover:underline disabled:opacity-50"
      >
        {remove.isPending ? 'Deleting…' : 'Delete'}
      </button>
      <button type="button" className={action} onClick={() => setConfirming(false)}>
        Keep
      </button>
      {remove.isError && (
        <span role="alert" className="text-destructive">
          {errorMessage(remove.error)}
        </span>
      )}
    </span>
  );
}

/** An inline reason picker under the comment; Other needs details. */
function ReportControl({ commentId }: { commentId: number }) {
  const report = useReportComment(commentId);
  const [open, setOpen] = useState(false);
  const [reason, setReason] = useState<ReportReason>();
  const [details, setDetails] = useState('');
  if (report.isSuccess)
    return (
      <span role="status" className="text-sm text-muted-foreground">
        {report.data}
      </span>
    );
  if (!open)
    return (
      <button type="button" className={action} onClick={() => setOpen(true)}>
        Report
      </button>
    );
  const name = `report-reason-${commentId}`;
  return (
    <form
      aria-label="Report comment"
      className="w-full space-y-2 rounded-xl border border-border p-3"
      onSubmit={(e) => {
        e.preventDefault();
        if (reason && canSubmitReport(reason, details)) report.mutate({ reason, details });
      }}
    >
      <fieldset className="space-y-1">
        <legend className="text-sm font-medium">Why are you reporting this comment?</legend>
        {REPORT_REASONS.map((r) => (
          <label key={r.value} className="flex items-center gap-2 text-sm">
            <input
              type="radio"
              name={name}
              value={r.value}
              checked={reason === r.value}
              onChange={() => setReason(r.value)}
            />
            {r.label}
          </label>
        ))}
      </fieldset>
      <label className="block text-sm text-muted-foreground">
        {reason === 'OTHER' ? 'Details (required)' : 'Details (optional)'}
        <textarea
          rows={2}
          maxLength={MAX_REPORT_DETAILS}
          value={details}
          onChange={(e) => setDetails(e.target.value)}
          className="mt-1 w-full resize-none rounded-xl border border-border bg-black p-2 text-sm text-foreground"
        />
      </label>
      {report.isError && (
        <p role="alert" className="text-sm text-destructive">
          {errorMessage(report.error)}
        </p>
      )}
      <div className="flex justify-end gap-3">
        <button type="button" className={action} onClick={() => setOpen(false)}>
          Cancel
        </button>
        <button
          type="submit"
          disabled={!canSubmitReport(reason, details) || report.isPending}
          className="rounded-lg bg-white px-3 py-1.5 text-sm font-semibold text-black disabled:opacity-50"
        >
          {report.isPending ? 'Sending…' : 'Submit report'}
        </button>
      </div>
    </form>
  );
}

function LiveComment({
  c,
  caseId,
  depth,
  mySeed,
}: {
  c: Comment;
  caseId: number;
  depth: number;
  mySeed?: string;
}) {
  const session = useSession();
  const [replying, setReplying] = useState(false);
  const [expanded, setExpanded] = useState(false);
  const size = depth === 0 ? 'lg' : depth === 1 ? 'md' : 'sm';
  const state = commentState(c);
  const live = state === 'live';

  const replies = expanded && (
    <CommentList caseId={caseId} parentCommentId={c.id} depth={depth + 1} mySeed={mySeed} />
  );

  return (
    <div>
      <div className="flex gap-3">
        {live ? (
          <UserAvatar
            seed={c.author!.avatarSeed}
            size={size}
            tone={c.author!.badgeType ? 'expert' : 'brand'}
          />
        ) : (
          <div
            aria-hidden
            className={cn(
              'shrink-0 rounded-full bg-muted',
              size === 'lg' ? 'size-10' : size === 'md' ? 'size-9' : 'size-7',
            )}
          />
        )}
        <div className="min-w-0 flex-1 space-y-1.5">
          {live ? (
            <>
              <CommentHeader
                comment={{
                  author: c.author!.displayName,
                  caseAuthor: c.caseAuthor,
                  badge: c.author!.badgeType ?? undefined,
                  ago: timeAgo(c.createdAt),
                }}
              />
              <p className="whitespace-pre-line break-words text-[15px] leading-relaxed text-foreground/90">
                {c.body}
              </p>
            </>
          ) : (
            <p className="pt-2 text-[15px] italic text-muted-foreground">
              {placeholderText(state as 'removed' | 'deleted')}
            </p>
          )}
          <div className="flex flex-wrap gap-4 empty:hidden">
            {live && session && !replying && (
              <button type="button" className={action} onClick={() => setReplying(true)}>
                Reply
              </button>
            )}
            {c.replyCount > 0 && (
              <button
                type="button"
                className={action}
                aria-expanded={expanded}
                onClick={() => setExpanded(!expanded)}
              >
                {expanded ? 'Hide replies' : `Show replies (${c.replyCount})`}
              </button>
            )}
            {live && mySeed && c.author!.avatarSeed === mySeed && (
              <DeleteControl caseId={caseId} commentId={c.id} />
            )}
            {session && canReport(c, mySeed) && <ReportControl commentId={c.id} />}
          </div>
          {replying && live && (
            <div className="pt-2">
              <CommentComposer
                caseId={caseId}
                parentCommentId={c.id}
                autoFocus
                avatarSeed={mySeed}
                label={`Reply to ${c.author?.displayName}`}
                placeholder="Add what you know"
                onPosted={() => {
                  setReplying(false);
                  setExpanded(true);
                }}
                onCancel={() => setReplying(false)}
              />
            </div>
          )}
          {replies && depth < MAX_INDENT && (
            <div className="mt-3 border-l border-border pl-4">{replies}</div>
          )}
        </div>
      </div>
      {/* Deeper replies sit outside this comment's avatar column, so they stop narrowing. */}
      {replies && depth >= MAX_INDENT && <div className="mt-5">{replies}</div>}
    </div>
  );
}

/** One level of the thread: top-level comments, or one comment's replies, loaded a page at a time. */
export function CommentList({
  caseId,
  parentCommentId,
  depth = 0,
  mySeed,
  empty,
}: {
  caseId: number;
  parentCommentId?: number;
  depth?: number;
  mySeed?: string;
  empty?: React.ReactNode;
}) {
  const comments = useCaseComments(caseId, parentCommentId);
  const list = comments.data?.pages.flatMap((page) => page.content ?? []) ?? [];
  const root = depth === 0;

  // Data first: a failed "older" page must not replace what is already loaded.
  if (!comments.data) {
    if (comments.isError) {
      return (
        <p role="alert" className="p-4 text-sm text-muted-foreground">
          {errorMessage(comments.error)}{' '}
          <button type="button" className="underline" onClick={() => comments.refetch()}>
            Try again
          </button>
        </p>
      );
    }
    return (
      <div
        className={cn('animate-pulse rounded-xl bg-muted', root ? 'm-4 h-24' : 'h-10')}
        aria-busy
      />
    );
  }
  if (list.length === 0) return root ? <>{empty}</> : null;

  return (
    <>
      <ol className={root ? 'divide-y divide-border' : 'space-y-5'}>
        {list.map((c) => (
          <li key={c.id} className={root ? 'p-4' : undefined}>
            <LiveComment c={c} caseId={caseId} depth={depth} mySeed={mySeed} />
          </li>
        ))}
      </ol>
      {comments.hasNextPage && (
        <div className={root ? 'border-t border-border p-3 text-center' : 'pt-3'}>
          {comments.isFetchNextPageError && (
            <span role="alert" className="mr-2 text-sm text-destructive">
              Couldn’t load more.
            </span>
          )}
          <button
            type="button"
            onClick={() => comments.fetchNextPage()}
            disabled={comments.isFetchingNextPage}
            className={action}
          >
            {comments.isFetchingNextPage
              ? 'Loading…'
              : comments.isFetchNextPageError
                ? 'Try again'
                : root
                  ? 'Show older comments'
                  : 'Show older replies'}
          </button>
        </div>
      )}
    </>
  );
}
