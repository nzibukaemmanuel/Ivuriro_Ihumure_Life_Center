import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { TopProgress } from '../../shared/ui/top-progress';
import { Router, RouterLink, RouterOutlet } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { MessageService } from '../../core/messages/message.service';
import { AppNotification, NotificationService } from '../../core/notifications/notification.service';
import { Header, HeaderUser } from '../header/header';
import { Sidebar } from '../sidebar/sidebar';

const DESKTOP_QUERY = '(min-width: 900px)';

/** Application frame: sidebar, header, routed content and footer. */
@Component({
  selector: 'app-shell',
  imports: [RouterOutlet, RouterLink, Header, Sidebar, TopProgress],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './shell.html',
  styleUrl: './shell.scss',
})
export class Shell implements OnInit {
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
  protected readonly notifications = inject(NotificationService);
  protected readonly messages = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly year = new Date().getFullYear();

  ngOnInit(): void {
    this.notifications.refresh();
    this.messages.refreshUnread();
    const timer = setInterval(() => {
      this.notifications.refresh();
      this.messages.refreshUnread();
    }, 60_000);
    this.destroyRef.onDestroy(() => clearInterval(timer));
  }

  protected openNotification(n: AppNotification): void {
    const go = () => {
      if (n.link) {
        void this.router.navigateByUrl(n.link);
      }
    };
    if (n.read) {
      go();
    } else {
      this.notifications.markRead(n.id).subscribe({ next: go, error: go });
    }
  }

  protected goTo(target: { url: string; fragment?: string }): void {
    void this.router.navigate([target.url], { fragment: target.fragment });
  }

  protected openMessages(): void {
    void this.router.navigate(['/messages']);
  }

  protected markAllRead(): void {
    this.notifications.markAllRead().subscribe();
  }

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
