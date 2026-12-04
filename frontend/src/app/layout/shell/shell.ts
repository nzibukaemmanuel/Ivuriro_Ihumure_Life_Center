import { ChangeDetectionStrategy, Component, signal } from '@angular/core';
import { RouterLink, RouterOutlet } from '@angular/router';
import { Header, HeaderUser } from '../header/header';
import { Sidebar } from '../sidebar/sidebar';

const DESKTOP_QUERY = '(min-width: 900px)';

/** Application frame: sidebar, header, routed content and footer. */
@Component({
  selector: 'app-shell',
  imports: [RouterOutlet, RouterLink, Header, Sidebar],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './shell.html',
  styleUrl: './shell.scss',
})
export class Shell {
  /** Open by default on wide screens, closed (overlay) on narrow ones. */
  protected readonly sidebarOpen = signal(
    typeof matchMedia === 'function' ? matchMedia(DESKTOP_QUERY).matches : true,
  );

  // Placeholder identity until authentication (Phase 2, step 8) supplies the signed-in user.
  protected readonly user: HeaderUser = { name: 'Dr. Sarah Johnson', role: 'Administrator' };
  protected readonly unreadNotifications = 3;
  protected readonly year = new Date().getFullYear();

  protected toggleSidebar(): void {
    this.sidebarOpen.update((open) => !open);
  }

  protected closeOnNarrow(): void {
    if (typeof matchMedia === 'function' && !matchMedia(DESKTOP_QUERY).matches) {
      this.sidebarOpen.set(false);
    }
  }
}
