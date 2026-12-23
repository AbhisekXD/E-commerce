"use client";
import { Button, MessagePage } from "@/shared/ui";

export default function ErrorPage({ error, reset }: { error: Error & { digest?: string }; reset: () => void }) {
  return (
    <MessagePage title="This page did not load" actions={<Button onClick={reset}>Try again</Button>}>
      <p role="alert">Something went wrong on our side.{error.digest && ` Reference: ${error.digest}`}</p>
    </MessagePage>
  );
}
