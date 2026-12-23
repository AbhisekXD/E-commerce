import { expect, it } from "vitest";
import { buttonClass } from "@/shared/ui/button-class";

it("a caller's padding and text size replace the defaults instead of competing with them", () => {
  expect(buttonClass().split(" ")).toEqual(expect.arrayContaining(["px-5", "text-base"]));
  const small = buttonClass("quiet", "px-0 text-sm text-danger").split(" ");
  expect(small).toEqual(expect.arrayContaining(["px-0", "text-sm", "text-danger"]));
  expect(small).not.toEqual(expect.arrayContaining(["px-5"]));
  expect(small).not.toEqual(expect.arrayContaining(["text-base"]));
});
