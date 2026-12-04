import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, input, output, signal } from '@angular/core';
import { ThemeService } from '../../core/theme/theme.service';
import { AppNotification } from '../../core/notifications/notification.service';
import { Avatar } from '../../shared/ui/avatar';

export interface HeaderUser {
  name: string;
  role: string;
}

@Component({
  selector: 'app-header',
  imports: [Avatar, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './header.html',
  styleUrl: './header.scss',
})
export class Header {
  protected readonly theme = inject(ThemeService);

  readonly user = input.required<HeaderUser>();
  readonly unreadNotifications = input(0);
  readonly notifications = input<readonly AppNotification[]>([]);
  readonly unreadMessages = input(0);
  readonly openMessages = output<void>();
  readonly openNotification = output<AppNotification>();
  readonly markAllRead = output<void>();
  protected readonly panelOpen = signal(false);

  protected togglePanel(): void {
    this.panelOpen.update((open) => !open);
  }

  protected choose(n: AppNotification): void {
    this.panelOpen.set(false);
    this.openNotification.emit(n);
  }
  readonly menuToggle = output<void>();
  readonly signOut = output<void>();
}
