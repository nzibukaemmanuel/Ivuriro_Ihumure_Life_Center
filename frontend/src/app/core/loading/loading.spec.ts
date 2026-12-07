import { HttpClient, HttpContext, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Loading } from '../../shared/ui/loading';
import { TopProgress } from '../../shared/ui/top-progress';
import { loadingInterceptor } from './loading.interceptor';
import { LoadingService, QUIET } from './loading.service';

describe('loading', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    TestBed.configureTestingModule({ providers: [provideHttpClient(withInterceptors([loadingInterceptor])), provideHttpClientTesting()] });
  });
  afterEach(() => vi.useRealTimers());

  it('shows the bar only once a request has waited a moment, and hides it when the answer arrives', () => {
    const loading = TestBed.inject(LoadingService);
    const http = TestBed.inject(HttpTestingController);
    TestBed.inject(HttpClient).get('/api/v1/patients').subscribe();
    expect(loading.busy()).toBe(true);
    expect(loading.visible()).toBe(false); // too quick to flash
    vi.advanceTimersByTime(200);
    expect(loading.visible()).toBe(true);
    http.expectOne('/api/v1/patients').flush([]);
    expect(loading.busy()).toBe(false);
    expect(loading.visible()).toBe(false);
  });

  it('stays visible until every waiting request has finished, even when one fails', () => {
    const loading = TestBed.inject(LoadingService);
    const http = TestBed.inject(HttpTestingController);
    const client = TestBed.inject(HttpClient);
    client.get('/api/v1/a').subscribe();
    client.get('/api/v1/b').subscribe({ error: () => undefined });
    vi.advanceTimersByTime(200);
    http.expectOne('/api/v1/a').flush([]);
    expect(loading.visible()).toBe(true);
    http.expectOne('/api/v1/b').flush('x', { status: 500, statusText: 'Server Error' });
    expect(loading.visible()).toBe(false);
  });

  it('ignores background calls and anything that is not our own API', () => {
    const loading = TestBed.inject(LoadingService);
    const http = TestBed.inject(HttpTestingController);
    const client = TestBed.inject(HttpClient);
    client.get('/api/v1/notifications', { context: new HttpContext().set(QUIET, true) }).subscribe();
    client.get('/assets/logo.svg').subscribe();
    expect(loading.busy()).toBe(false);
    http.expectOne('/api/v1/notifications').flush([]);
    http.expectOne('/assets/logo.svg').flush('');
  });

  it('draws the bar and the spinner', () => {
    const loading = TestBed.inject(LoadingService);
    const bar = TestBed.createComponent(TopProgress);
    bar.detectChanges();
    expect(bar.nativeElement.querySelector('[role="progressbar"]')).toBeNull();
    loading.start();
    vi.advanceTimersByTime(200);
    bar.detectChanges();
    expect(bar.nativeElement.querySelector('[role="progressbar"]')).not.toBeNull();
    loading.stop();

    const spinner = TestBed.createComponent(Loading);
    spinner.componentRef.setInput('label', 'Loading appointments…');
    spinner.detectChanges();
    expect(spinner.nativeElement.querySelector('[role="status"]')?.textContent).toContain('Loading appointments…');
  });
});
