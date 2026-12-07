import { HttpClient, HttpContext } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { Observable, tap } from 'rxjs';
import { QUIET } from '../loading/loading.service';

/** A message as the signed-in person sees it. `other` is the person on the other end (sender in the inbox, recipient in Sent). */
export interface Message {
  id: string;
  otherId: string;
  otherName: string;
  subject: string;
  body: string;
  createdAt: string;
  read: boolean;
}

export interface Colleague {
  id: string;
  name: string;
  role: string;
}

export interface NewMessage {
  recipientId: string;
  subject: string;
  body: string;
}

export const MAX_SUBJECT = 150;
export const MAX_BODY = 2000;

const URL = '/api/v1/messages';

/** The signed-in person's own messages. The header and sidebar read `unread`; call `refreshUnread` to look again. */
@Injectable({ providedIn: 'root' })
export class MessageService {
  private readonly http = inject(HttpClient);

  readonly unread = signal(0);

  refreshUnread(): void {
    this.http.get<{ unread: number }>(`${URL}/unread-count`, { context: new HttpContext().set(QUIET, true) }).subscribe({
      next: (r) => this.unread.set(r.unread),
      // The badge is a convenience: if it cannot load, leave what is shown and try again next time.
      error: () => undefined,
    });
  }

  inbox(): Observable<Message[]> {
    return this.http.get<Message[]>(`${URL}/inbox`);
  }

  sent(): Observable<Message[]> {
    return this.http.get<Message[]>(`${URL}/sent`);
  }

  people(): Observable<Colleague[]> {
    return this.http.get<Colleague[]>(`${URL}/people`);
  }

  send(message: NewMessage): Observable<Message> {
    return this.http.post<Message>(URL, message);
  }

  /** Removes a message from your own list; the other person keeps theirs. */
  remove(id: string): Observable<void> {
    return this.http.delete<void>(`${URL}/${id}`).pipe(tap(() => this.refreshUnread()));
  }

  markRead(id: string): Observable<void> {
    return this.http.post<void>(`${URL}/${id}/read`, {}).pipe(tap(() => this.refreshUnread()));
  }
}
