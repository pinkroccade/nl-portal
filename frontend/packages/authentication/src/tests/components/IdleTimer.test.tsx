/*
 * Copyright 2026 PinkRoccade Local Government B.V.
 *
 * Licensed under EUPL, Version 1.2 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" basis,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, type ReactElement } from "react";
import { createRoot, type Root } from "react-dom/client";
import IdleTimer from "../../components/IdleTimer";

const MINUUT = 60 * 1000;

(
  globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }
).IS_REACT_ACT_ENVIRONMENT = true;

let container: HTMLDivElement;
let root: Root;

const render = (element: ReactElement) => {
  act(() => root.render(element));
  return {
    rerender: (next: ReactElement) => act(() => root.render(next)),
    unmount: () => act(() => root.unmount()),
  };
};

describe("IdleTimer", () => {
  beforeEach(() => {
    vi.useFakeTimers();
    container = document.createElement("div");
    document.body.appendChild(container);
    root = createRoot(container);
  });

  afterEach(() => {
    act(() => root.unmount());
    container.remove();
    vi.useRealTimers();
  });

  it("roept onTimeOut aan na de ingestelde tijd zonder activiteit", () => {
    const onTimeOut = vi.fn();
    render(<IdleTimer idleTimeoutMinutes={2} onTimeOut={onTimeOut} />);

    vi.advanceTimersByTime(2 * MINUUT - 1);
    expect(onTimeOut).not.toHaveBeenCalled();
    vi.advanceTimersByTime(1);
    expect(onTimeOut).toHaveBeenCalledTimes(1);
  });

  it("start de teller opnieuw bij activiteit", () => {
    const onTimeOut = vi.fn();
    render(<IdleTimer idleTimeoutMinutes={2} onTimeOut={onTimeOut} />);

    vi.advanceTimersByTime(MINUUT);
    window.dispatchEvent(new Event("keydown"));
    vi.advanceTimersByTime(2 * MINUUT - 1);
    expect(onTimeOut).not.toHaveBeenCalled();
    vi.advanceTimersByTime(1);
    expect(onTimeOut).toHaveBeenCalledTimes(1);
  });

  it("roept de laatste onTimeOut aan, niet die van de eerste render", () => {
    const eerste = vi.fn();
    const laatste = vi.fn();
    const { rerender } = render(
      <IdleTimer idleTimeoutMinutes={2} onTimeOut={eerste} />,
    );
    rerender(<IdleTimer idleTimeoutMinutes={2} onTimeOut={laatste} />);

    vi.advanceTimersByTime(2 * MINUUT);
    expect(eerste).not.toHaveBeenCalled();
    expect(laatste).toHaveBeenCalledTimes(1);
  });

  it("gebruikt een gewijzigde idleTimeoutMinutes", () => {
    const onTimeOut = vi.fn();
    const { rerender } = render(
      <IdleTimer idleTimeoutMinutes={10} onTimeOut={onTimeOut} />,
    );
    rerender(<IdleTimer idleTimeoutMinutes={1} onTimeOut={onTimeOut} />);

    vi.advanceTimersByTime(MINUUT);
    expect(onTimeOut).toHaveBeenCalledTimes(1);
  });

  it("start de teller niet opnieuw als alleen onTimeOut verandert", () => {
    const onTimeOut = vi.fn();
    const { rerender } = render(
      <IdleTimer idleTimeoutMinutes={2} onTimeOut={() => {}} />,
    );
    vi.advanceTimersByTime(MINUUT);
    rerender(<IdleTimer idleTimeoutMinutes={2} onTimeOut={onTimeOut} />);

    vi.advanceTimersByTime(MINUUT);
    expect(onTimeOut).toHaveBeenCalledTimes(1);
  });

  it("ruimt timer en luisteraars op bij unmount", () => {
    const onTimeOut = vi.fn();
    const { unmount } = render(
      <IdleTimer idleTimeoutMinutes={2} onTimeOut={onTimeOut} />,
    );
    unmount();

    window.dispatchEvent(new Event("keydown"));
    vi.advanceTimersByTime(5 * MINUUT);
    expect(onTimeOut).not.toHaveBeenCalled();
  });
});
