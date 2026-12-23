import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { connect, parseMessage } from "@/features/live/connect";
import { FakeStream } from "./setup";

beforeEach(() => vi.useFakeTimers());
afterEach(() => { vi.useRealTimers(); });

it("ignores broken messages", () => {
  expect(parseMessage("nope")).toBeNull();
  expect(parseMessage('{"type":"other","id":1,"data":{}}')).toBeNull();
  expect(parseMessage('{"type":"stock","id":"5","data":{"status":"LOW_STOCK"},"version":2}')).toMatchObject({ id: 5, version: 2 });
});

it("reports its state, passes messages on, and reconnects after an error", async () => {
  const onMessage = vi.fn(), onState = vi.fn();
  const stop = connect("/live/x", { onMessage, onState });
  const [first] = FakeStream.all;
  first?.onopen?.();
  first?.send({ type: "stock", id: 1, data: {}, version: 1 });
  first?.send("broken");
  expect(onState).toHaveBeenLastCalledWith(true);
  expect(onMessage).toHaveBeenCalledOnce();
  first?.onerror?.();
  expect(first?.closed).toBe(true);
  expect(onState).toHaveBeenLastCalledWith(false);
  await vi.advanceTimersByTimeAsync(1_600);
  expect(FakeStream.all).toHaveLength(2);
  stop();
  await vi.advanceTimersByTimeAsync(60_000);
  expect(FakeStream.all).toHaveLength(2);
});

it("stops for good when no ticket is given, retries when the ticket call fails", async () => {
  const none = connect("/live/me/orders", { onMessage: vi.fn(), onState: vi.fn(), prepare: () => Promise.resolve(false) });
  await vi.advanceTimersByTimeAsync(60_000);
  expect(FakeStream.all).toHaveLength(0);
  none();
  const prepare = vi.fn().mockRejectedValueOnce(new Error("offline")).mockResolvedValue(true);
  const stop = connect("/live/me/orders", { onMessage: vi.fn(), onState: vi.fn(), prepare });
  await vi.advanceTimersByTimeAsync(2_000);
  expect(FakeStream.all).toHaveLength(1);
  stop();
});

it("closes while the tab is hidden", async () => {
  const hidden = vi.spyOn(document, "hidden", "get").mockReturnValue(false);
  const stop = connect("/live/x", { onMessage: vi.fn(), onState: vi.fn() });
  hidden.mockReturnValue(true);
  document.dispatchEvent(new Event("visibilitychange"));
  expect(FakeStream.all[0]?.closed).toBe(true);
  hidden.mockReturnValue(false);
  document.dispatchEvent(new Event("visibilitychange"));
  await vi.advanceTimersByTimeAsync(0);
  expect(FakeStream.all).toHaveLength(2);
  stop();
});
