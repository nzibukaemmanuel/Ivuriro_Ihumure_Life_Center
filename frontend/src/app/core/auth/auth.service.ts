import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable, catchError, finalize, map, of, shareReplay, switchMap, tap } from 'rxjs';
import { CurrentUser, TokenResponse } from './auth.models';

const BASE = '/api/v1/auth';
/** The backend refuses refresh/logout without this header, which blocks cross-site form posts. */
export const CLIENT_HEADER = 'X-CMS-Client';

/**
 * Holds the signed-in session. The access token lives in memory only (never localStorage, so XSS cannot
 * lift it from storage); the refresh token is an HttpOnly cookie the browser manages.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);

  private readonly _token = signal<string | null>(null);
  private readonly _user = signal<CurrentUser | null>(null);
  private inflightRefresh: Observable<string> | null = null;

  readonly user = computed(() => this._user());
  readonly isAuthenticated = computed(() => this._user() !== null);
  readonly mustChangePassword = computed(() => this._user()?.mustChangePassword ?? false);

  accessToken(): string | null {
    return this._token();
  }

  hasPermission(permission: string): boolean {
    return this._user()?.permissions.includes(permission) ?? false;
  }

  login(email: string, password: string): Observable<CurrentUser> {
    return this.http
      .post<TokenResponse>(`${BASE}/login`, { email, password })
      .pipe(switchMap((t) => this.accept(t)));
  }

  changePassword(currentPassword: string, newPassword: string): Observable<CurrentUser> {
    return this.http
      .post<TokenResponse>(`${BASE}/change-password`, { currentPassword, newPassword })
      .pipe(switchMap((t) => this.accept(t)));
  }

  /**
   * Gets a new access token from the refresh cookie. Concurrent callers share one request: the
   * server rotates the refresh token on every use, so a second parallel call would look like reuse
   * of a stolen token and revoke the whole session.
   */
  refresh(): Observable<string> {
    if (!this.inflightRefresh) {
      this.inflightRefresh = this.http
        .post<TokenResponse>(`${BASE}/refresh`, null, { headers: this.clientHeader() })
        .pipe(
          tap((t) => this._token.set(t.accessToken)),
          map((t) => t.accessToken),
          finalize(() => (this.inflightRefresh = null)),
          shareReplay({ bufferSize: 1, refCount: false }),
        );
    }
    return this.inflightRefresh;
  }

  /** Called once at start-up: turns a surviving refresh cookie back into a session, or stays signed out. */
  restore(): Observable<CurrentUser | null> {
    return this.refresh().pipe(
      switchMap(() => this.loadUser()),
      catchError(() => {
        this.clear();
        return of(null);
      }),
    );
  }

  logout(): Observable<void> {
    return this.http.post<void>(`${BASE}/logout`, null, { headers: this.clientHeader() }).pipe(
      catchError(() => of(undefined)),
      tap(() => this.clear()),
      map(() => undefined),
    );
  }

  /** Drops local state without calling the server (used when the server already said the session is over). */
  clear(): void {
    this._token.set(null);
    this._user.set(null);
  }

  private accept(t: TokenResponse): Observable<CurrentUser> {
    this._token.set(t.accessToken);
    return this.loadUser();
  }

  private loadUser(): Observable<CurrentUser> {
    return this.http.get<CurrentUser>(`${BASE}/me`).pipe(tap((u) => this._user.set(u)));
  }

  private clientHeader(): HttpHeaders {
    return new HttpHeaders({ [CLIENT_HEADER]: 'web' });
  }
}
