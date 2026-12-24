"use client";
import { X } from "lucide-react";
import { Dialog as Radix } from "radix-ui";
import type { ReactNode } from "react";
import { Button } from "./button";
import type { ButtonTone } from "./button-class";

interface Props { open: boolean; onOpenChange: (open: boolean) => void; title: string; description?: string; children: ReactNode }

export function Dialog({ open, onOpenChange, title, description, children }: Props) {
  return (
    <Radix.Root open={open} onOpenChange={onOpenChange}>
      <Radix.Portal>
        <Radix.Overlay className="anim-fade fixed inset-0 z-40 bg-ink/55" />
        <Radix.Content {...(!description && { "aria-describedby": undefined })}
          className="anim-rise fixed inset-x-4 bottom-4 z-40 max-h-[calc(100dvh-2rem)] overflow-y-auto rounded-sm bg-white p-6 shadow-float sm:inset-x-auto sm:top-1/2 sm:bottom-auto sm:left-1/2 sm:w-[30rem] sm:-translate-x-1/2 sm:-translate-y-1/2">
          <div className="flex items-start justify-between gap-4">
            <Radix.Title className="text-xl">{title}</Radix.Title>
            <Radix.Close aria-label="Close" className="-mt-2 -mr-2 grid size-11 shrink-0 place-items-center rounded-sm hover:bg-plate"><X aria-hidden className="size-5" /></Radix.Close>
          </div>
          {description && <Radix.Description className="mt-2 text-muted">{description}</Radix.Description>}
          <div className="mt-6">{children}</div>
        </Radix.Content>
      </Radix.Portal>
    </Radix.Root>
  );
}

interface ConfirmProps extends Omit<Props, "children"> { children?: ReactNode; confirm: string; cancel: string; tone?: ButtonTone; busy: boolean; onConfirm: () => void }

export function ConfirmDialog({ confirm, cancel, tone = "danger", busy, onConfirm, children, ...dialog }: ConfirmProps) {
  return (
    <Dialog {...dialog}>
      {children && <div className="mb-6">{children}</div>}
      <div className="flex flex-wrap justify-end gap-3">
        <Button tone="secondary" onClick={() => dialog.onOpenChange(false)}>{cancel}</Button>
        <Button tone={tone} busy={busy} onClick={onConfirm}>{confirm}</Button>
      </div>
    </Dialog>
  );
}
