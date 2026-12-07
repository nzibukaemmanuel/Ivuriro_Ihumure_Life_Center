import { HttpClient, HttpContext } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { Observable, tap } from 'rxjs';
import { QUIET } from '../loading/loading.service';

export interface AppNotification {
  id: string;
  kind: string;
  title: string;
  link: string | null;
  createdAt: string;
  read: boolean;
}

interface Inbox {
  items: AppNotification[];
  unread: number;
}

const URL = '/api/v1/notifications';

/** The signed-in person's own notifications. The bell reads `items` and `unread`; call `refresh` to look again. */
@Injectable({ providedIn: 'root' })
export class NotificationService {
  private readonly http = inject(HttpClient);

  readonly items = signal<AppNotification[]>([]);
  readonly unread = signal(0);

  refresh(): void {
    this.http.get<Inbox>(URL, { context: new HttpContext().set(QUIET, true) }).subscribe({
      next: (inbox) => {
        this.items.set(inbox.items);
        this.unread.set(inbox.unread);
      },
      // The bell is a convenience: if it cannot load, leave what is shown and try again next time.
      error: () => undefined,
    });
  }

  markRead(id: string): Observable<void> {
    return this.http.post<void>(`${URL}/${id}/read`, {}).pipe(tap(() => this.refresh()));
  }

  markAllRead(): Observable<void> {
    return this.http.post<void>(`${URL}/read-all`, {}).pipe(tap(() => this.refresh()));
  }
}
