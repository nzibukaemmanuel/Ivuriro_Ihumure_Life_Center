import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { Router, RouterLink, RouterOutlet } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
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

  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  protected readonly user = computed<HeaderUser>(() => {
    const u = this.auth.user();
    return { name: u?.fullName ?? '', role: roleLabel(u?.roles[0]) };
  });
  protected readonly unreadNotifications = 3;
  protected readonly year = new Date().getFullYear();

  protected signOut(): void {
    this.auth.logout().subscribe(() => void this.router.navigate(['/login']));
  }

  protected toggleSidebar(): void {
    this.sidebarOpen.update((open) => !open);
  }

  protected closeOnNarrow(): void {
    if (typeof matchMedia === 'function' && !matchMedia(DESKTOP_QUERY).matches) {
      this.sidebarOpen.set(false);
    }
  }
}

/** ADMINISTRATOR -> Administrator */
function roleLabel(code: string | undefined): string {
  return code ? code.charAt(0) + code.slice(1).toLowerCase().replaceAll('_', ' ') : '';
}
