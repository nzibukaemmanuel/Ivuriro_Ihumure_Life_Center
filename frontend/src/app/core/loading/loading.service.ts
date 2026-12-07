import { HttpContextToken } from '@angular/common/http';
import { Injectable, computed, signal } from '@angular/core';

/** Set on a request that runs quietly in the background (the bell, search-as-you-type): it never shows the progress bar. */
export const QUIET = new HttpContextToken<boolean>(() => false);

/** How long a request must take before the progress bar appears, so fast answers do not flash it. */
const SHOW_AFTER_MS = 150;

/** Counts the requests waiting on the server. The progress bar at the top of the page reads `visible`. */
@Injectable({ providedIn: 'root' })
export class LoadingService {
  private readonly pending = signal(0);
  private readonly late = signal(false);
  private timer: ReturnType<typeof setTimeout> | null = null;

  readonly busy = computed(() => this.pending() > 0);
  /** True once something has been waiting longer than a moment. */
  readonly visible = computed(() => this.busy() && this.late());

  start(): void {
    this.pending.update((n) => n + 1);
    if (this.pending() === 1 && this.timer === null) {
      this.timer = setTimeout(() => {
        this.timer = null;
        this.late.set(true);
      }, SHOW_AFTER_MS);
    }
  }

  stop(): void {
    this.pending.update((n) => Math.max(0, n - 1));
    if (this.pending() === 0) {
      if (this.timer !== null) {
        clearTimeout(this.timer);
        this.timer = null;
      }
      this.late.set(false);
    }
  }
}
