"use client";
import Link from "next/link";
import { useState } from "react";
import { ApiError, errorText } from "@/shared/api/errors";
import { cx } from "@/shared/lib/cx";
import { dateTime } from "@/shared/lib/format";
import { safeRedirect } from "@/shared/lib/url";
import { Button, Empty, Notice, Skeletons } from "@/shared/ui";
import { useMarkRead, useNotifications } from "./useNotifications";

export function NotificationList() {
  const [page, setPage] = useState(0);
  const list = useNotifications(page);
  const read = useMarkRead();
  // An API without this feature answers 404. The live messages and the order pages still work.
  if (list.error instanceof ApiError && list.error.code === "RESOURCE_NOT_FOUND") return <Empty title="Notifications are not available yet">Your order pages always show the latest status.</Empty>;
  if (list.isError) return <Notice tone="danger">{errorText(list.error)}</Notice>;
  if (!list.data) return <Skeletons rows={4} className="h-16" />;
  if (list.data.totalItems === 0) return <Empty title="No notifications">Messages about your orders appear here.</Empty>;
  return (
    <>
      <ul role="list" className="divide-y divide-line border-y border-line">
        {list.data.items.map((n) => (
          <li key={n.id} className="flex flex-wrap items-center gap-x-4 gap-y-2 py-4">
            <span className="size-2.5 shrink-0">{!n.read && <span className="block size-2.5 rounded-full bg-brand"><span className="sr-only">Unread</span></span>}</span>
            <div className="min-w-0 flex-1 basis-48">
              <p className={cx(!n.read && "font-semibold")}>
                {n.link ? <Link className="hover:underline" href={safeRedirect(n.link)} onClick={() => { if (!n.read) read.mutate(n.id); }}>{n.title}</Link> : n.title}
              </p>
              <p className="text-sm text-muted">{dateTime(n.createdAt)}</p>
            </div>
            {!n.read && <Button tone="quiet" className="px-3 text-sm" aria-label={`Mark as read: ${n.title}`} busy={read.isPending && read.variables === n.id} onClick={() => read.mutate(n.id)}>Mark as read</Button>}
          </li>
        ))}
      </ul>
      {list.data.totalPages > 1 && (
        <div className="mt-6 flex items-center gap-3">
          <Button tone="secondary" disabled={page === 0} onClick={() => setPage(page - 1)}>Newer</Button>
          <Button tone="secondary" disabled={list.data.last} onClick={() => setPage(page + 1)}>Older</Button>
        </div>
      )}
    </>
  );
}
