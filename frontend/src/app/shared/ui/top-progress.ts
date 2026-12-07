import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { LoadingService } from '../../core/loading/loading.service';

/** A thin moving bar across the top of the page while the app is waiting on the server. */
@Component({
  selector: 'app-top-progress',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (loading.visible()) {
      <div class="bar" role="progressbar" aria-label="Loading" aria-busy="true"><span></span></div>
    }
  `,
  styles: `
    .bar { position: fixed; inset: 0 0 auto 0; height: 3px; z-index: 1000; overflow: hidden; background: var(--c-primary-soft); }
    span { display: block; height: 100%; width: 40%; background: var(--c-primary); border-radius: 0 3px 3px 0; animation: slide 1.1s ease-in-out infinite; }
    @keyframes slide { 0% { transform: translateX(-100%); } 100% { transform: translateX(260%); } }
    @media (prefers-reduced-motion: reduce) { span { width: 100%; animation: none; opacity: 0.7; } }
  `,
})
export class TopProgress {
  protected readonly loading = inject(LoadingService);
}
