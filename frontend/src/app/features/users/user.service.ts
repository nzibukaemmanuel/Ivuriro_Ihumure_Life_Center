import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { Page } from '../patients/patient.models';
import { Role, StaffDetails, UserAccount, UserQuery } from './user.models';

const USERS = '/api/v1/users';

/** Thin typed wrapper over the user and role endpoints (administrators only; the server enforces it). */
@Injectable({ providedIn: 'root' })
export class UserService {
  private readonly http = inject(HttpClient);

  list(q: UserQuery): Observable<Page<UserAccount>> {
    let params = new HttpParams().set('page', q.page).set('size', q.size).set('sort', 'fullName');
    if (q.search.trim()) {
      params = params.set('search', q.search.trim());
    }
    if (q.status) {
      params = params.set('status', q.status);
    }
    if (q.createdFrom) {
      params = params.set('createdFrom', q.createdFrom);
    }
    if (q.createdTo) {
      params = params.set('createdTo', q.createdTo);
    }
    return this.http.get<Page<UserAccount>>(USERS, { params });
  }

  get(id: string): Observable<UserAccount> {
    return this.http.get<UserAccount>(`${USERS}/${id}`);
  }

  roles(): Observable<Role[]> {
    return this.http.get<Role[]>('/api/v1/roles');
  }

  create(u: { email: string; fullName: string; temporaryPassword: string; roleCodes: string[] } & StaffDetails): Observable<UserAccount> {
    return this.http.post<UserAccount>(USERS, u);
  }

  update(id: string, u: { fullName: string; roleCodes: string[] } & StaffDetails): Observable<UserAccount> {
    return this.http.put<UserAccount>(`${USERS}/${id}`, u);
  }

  deactivate(id: string): Observable<UserAccount> {
    return this.http.post<UserAccount>(`${USERS}/${id}/deactivate`, {});
  }

  activate(id: string): Observable<UserAccount> {
    return this.http.post<UserAccount>(`${USERS}/${id}/activate`, {});
  }

  resetPassword(id: string, temporaryPassword: string): Observable<void> {
    return this.http.post<void>(`${USERS}/${id}/reset-password`, { temporaryPassword });
  }
}

/** A random temporary password that satisfies the length rule and mixes letters, digits and a symbol. */
export function generatePassword(length = 16): string {
  const sets = ['ABCDEFGHJKLMNPQRSTUVWXYZ', 'abcdefghijkmnopqrstuvwxyz', '23456789', '!@#$%*?'];
  const all = sets.join('');
  const pick = (chars: string) => chars[crypto.getRandomValues(new Uint32Array(1))[0] % chars.length];
  const out = sets.map(pick); // at least one of each kind
  while (out.length < length) {
    out.push(pick(all));
  }
  for (let i = out.length - 1; i > 0; i--) {
    const j = crypto.getRandomValues(new Uint32Array(1))[0] % (i + 1);
    [out[i], out[j]] = [out[j], out[i]];
  }
  return out.join('');
}
