import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { authGuard, guestGuard, sessionGuard } from './auth.guards';
import { authInterceptor } from './auth.interceptor';
import { AuthService } from './auth.service';

const ME = {
  id: 'u1', email: 'a@b.c', fullName: 'Ada Admin', mustChangePassword: false,
  roles: ['ADMINISTRATOR'], permissions: ['USER_READ'],
};
const token = (t: string, mustChange = false) => ({
  accessToken: t, tokenType: 'Bearer', expiresAt: '2030-01-01T00:00:00Z', mustChangePassword: mustChange,
});

describe('authentication', () => {
  let http: HttpTestingController;
  let auth: AuthService;
  let client: HttpClient;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    auth = TestBed.inject(AuthService);
    client = TestBed.inject(HttpClient);
  });

  afterEach(() => http.verify());

  function signIn(): void {
    auth.login('a@b.c', 'pw').subscribe();
    http.expectOne('/api/v1/auth/login').flush(token('T1'));
    http.expectOne('/api/v1/auth/me').flush(ME);
  }

  it('login keeps the token and user in memory, not in browser storage', () => {
    signIn();
    expect(auth.isAuthenticated()).toBe(true);
    expect(auth.user()?.fullName).toBe('Ada Admin');
    expect(auth.hasPermission('USER_READ')).toBe(true);
    expect(auth.hasPermission('AUDIT_READ')).toBe(false);
    expect(JSON.stringify({ ...localStorage, ...sessionStorage })).not.toContain('T1');
  });

  it('adds the bearer token to API calls only', () => {
    signIn();
    client.get('/api/v1/users').subscribe();
    expect(http.expectOne('/api/v1/users').request.headers.get('Authorization')).toBe('Bearer T1');

    client.get('https://other.example/data').subscribe();
    expect(http.expectOne('https://other.example/data').request.headers.has('Authorization')).toBe(false);
  });

  it('refreshes once and retries when a call returns 401', () => {
    signIn();
    let result: unknown;
    client.get('/api/v1/users').subscribe((r) => (result = r));
    http.expectOne('/api/v1/users').flush(null, { status: 401, statusText: 'Unauthorized' });

    const refresh = http.expectOne('/api/v1/auth/refresh');
    expect(refresh.request.headers.get('X-CMS-Client')).toBe('web');
    refresh.flush(token('T2'));

    const retry = http.expectOne('/api/v1/users');
    expect(retry.request.headers.get('Authorization')).toBe('Bearer T2');
    retry.flush({ ok: true });
    expect(result).toEqual({ ok: true });
  });

  it('shares ONE refresh between simultaneous 401s (rotation would otherwise look like token theft)', () => {
    signIn();
    client.get('/api/v1/a').subscribe();
    client.get('/api/v1/b').subscribe();
    http.expectOne('/api/v1/a').flush(null, { status: 401, statusText: 'Unauthorized' });
    http.expectOne('/api/v1/b').flush(null, { status: 401, statusText: 'Unauthorized' });

    http.expectOne('/api/v1/auth/refresh').flush(token('T2')); // expectOne fails if there are two

    http.expectOne('/api/v1/a').flush({});
    http.expectOne('/api/v1/b').flush({});
  });

  it('signs out and goes to /login when the refresh fails', () => {
    signIn();
    const router = TestBed.inject(Router);
    const navigate = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    let failed = false;
    client.get('/api/v1/users').subscribe({ error: () => (failed = true) });
    http.expectOne('/api/v1/users').flush(null, { status: 401, statusText: 'Unauthorized' });
    http.expectOne('/api/v1/auth/refresh').flush(null, { status: 401, statusText: 'Unauthorized' });

    expect(failed).toBe(true);
    expect(auth.isAuthenticated()).toBe(false);
    expect(navigate).toHaveBeenCalledWith(['/login']);
  });

  it('does not try to refresh after a failed login', () => {
    let status = 0;
    auth.login('a@b.c', 'bad').subscribe({ error: (e) => (status = e.status) });
    http.expectOne('/api/v1/auth/login').flush(null, { status: 401, statusText: 'Unauthorized' });
    expect(status).toBe(401);
  });

  it('restore resumes a session from the cookie, or stays signed out', () => {
    auth.restore().subscribe();
    http.expectOne('/api/v1/auth/refresh').flush(token('T9'));
    http.expectOne('/api/v1/auth/me').flush(ME);
    expect(auth.isAuthenticated()).toBe(true);

    auth.clear();
    auth.restore().subscribe();
    http.expectOne('/api/v1/auth/refresh').flush(null, { status: 401, statusText: 'Unauthorized' });
    expect(auth.isAuthenticated()).toBe(false);
  });

  it('logout clears local state even when the server call fails', () => {
    signIn();
    auth.logout().subscribe();
    const req = http.expectOne('/api/v1/auth/logout');
    expect(req.request.headers.get('X-CMS-Client')).toBe('web');
    req.flush(null, { status: 500, statusText: 'Server Error' });
    expect(auth.isAuthenticated()).toBe(false);
    expect(auth.accessToken()).toBeNull();
  });

  describe('guards', () => {
    const run = (guard: typeof authGuard) =>
      TestBed.runInInjectionContext(() => guard({} as never, {} as never));
    const path = (r: unknown) => TestBed.inject(Router).serializeUrl(r as never);

    it('send signed-out visitors to /login and let guests in', () => {
      expect(path(run(authGuard))).toBe('/login');
      expect(path(run(sessionGuard))).toBe('/login');
      expect(run(guestGuard)).toBe(true);
    });

    it('let signed-in users through and keep them off the login page', () => {
      signIn();
      expect(run(authGuard)).toBe(true);
      expect(run(sessionGuard)).toBe(true);
      expect(path(run(guestGuard))).toBe('/dashboard');
    });

    it('force a temporary-password user to /change-password', () => {
      auth.login('a@b.c', 'pw').subscribe();
      http.expectOne('/api/v1/auth/login').flush(token('T1', true));
      http.expectOne('/api/v1/auth/me').flush({ ...ME, mustChangePassword: true });

      expect(path(run(authGuard))).toBe('/change-password');
      expect(run(sessionGuard)).toBe(true);
      expect(path(run(guestGuard))).toBe('/change-password');
    });
  });
});
