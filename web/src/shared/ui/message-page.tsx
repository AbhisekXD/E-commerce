import type { ReactNode } from "react";

export function MessagePage({ title, children, actions }: { title: string; children: ReactNode; actions?: ReactNode }) {
  return (
    <main id="main" className="shell flex max-w-3xl flex-1 flex-col justify-center py-20">
      <h1 className="text-2xl">{title}</h1>
      <div className="mt-3 max-w-xl text-lg text-muted">{children}</div>
      {actions && <div className="mt-8 flex flex-wrap gap-3">{actions}</div>}
    </main>
  );
}
