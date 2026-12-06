import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, ElementRef, HostListener, inject, input, output, signal } from '@angular/core';
import { ThemeService } from '../../core/theme/theme.service';
import { AppNotification } from '../../core/notifications/notification.service';
import { HeaderSearch } from '../search/header-search';
import { Avatar } from '../../shared/ui/avatar';

export interface HeaderUser {
  name: string;
  role: string;
}

@Component({
  selector: 'app-header',
  imports: [Avatar, DatePipe, HeaderSearch],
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
  protected readonly accountOpen = signal(false);
  readonly navigate = output<{ url: string; fragment?: string }>();
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  protected pick(url: string, fragment?: string): void {
    this.accountOpen.set(false);
    this.navigate.emit({ url, fragment });
  }

  @HostListener('document:click', ['$event'])
  protected outsideClick(e: Event): void {
    if (!this.host.nativeElement.querySelector('.account')?.contains(e.target as Node)) this.accountOpen.set(false);
  }

  @HostListener('keydown.escape')
  protected escape(): void {
    this.accountOpen.set(false);
    this.panelOpen.set(false);
  }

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
