import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { MessageService } from '../../core/messages/message.service';
import { NAV_ITEMS } from '../nav-items';

@Component({
  selector: 'app-sidebar',
  imports: [RouterLink, RouterLinkActive],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './sidebar.html',
  styleUrl: './sidebar.scss',
})
export class Sidebar {
  private readonly auth = inject(AuthService);
  private readonly messages = inject(MessageService);

  /** Entries that need a permission appear only for people who hold it. */
  protected readonly items = computed(() =>
    NAV_ITEMS.filter((i) => !i.permission || this.auth.hasPermission(i.permission)).map((i) => (i.path === '/messages' ? { ...i, badge: this.messages.unread() } : i)),
  );
}
