import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { Avatar } from '../../shared/ui/avatar';

export interface HeaderUser {
  name: string;
  role: string;
}

@Component({
  selector: 'app-header',
  imports: [Avatar],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './header.html',
  styleUrl: './header.scss',
})
export class Header {
  readonly user = input.required<HeaderUser>();
  readonly unreadNotifications = input(0);
  readonly menuToggle = output<void>();
  readonly signOut = output<void>();
}
