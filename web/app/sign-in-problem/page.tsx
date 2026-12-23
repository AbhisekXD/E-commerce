import type { Metadata } from "next";
import { buttonClass, MessagePage, ServerLink } from "@/shared/ui";

export const metadata: Metadata = { title: "Sign-in problem", robots: { index: false } };

export default function SignInProblem() {
  return (
    <MessagePage title="Sign-in did not finish" actions={<ServerLink href="/login" className={buttonClass()}>Sign in again</ServerLink>}>
      The sign-in was cancelled or took too long. Your account is unchanged.
    </MessagePage>
  );
}
