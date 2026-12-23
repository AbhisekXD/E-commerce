import { render } from "@testing-library/react";
import type { ReactElement } from "react";
import { QueryProvider } from "@/providers/QueryProvider";
import { Toaster } from "@/shared/ui";

export const show = (ui: ReactElement) => render(<QueryProvider>{ui}<Toaster /></QueryProvider>);
