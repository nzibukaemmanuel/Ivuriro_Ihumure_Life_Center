import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { ApplicationConfig, inject, provideAppInitializer, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideRouter, withComponentInputBinding, withInMemoryScrolling } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { routes } from './app.routes';
import { authInterceptor } from './core/auth/auth.interceptor';
import { loadingInterceptor } from './core/loading/loading.interceptor';
import { AuthService } from './core/auth/auth.service';
import { setExportRecorder } from './shared/export';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes, withComponentInputBinding(), withInMemoryScrolling({ anchorScrolling: 'enabled' })),
    provideHttpClient(withInterceptors([loadingInterceptor, authInterceptor])),
    // Before the first route is chosen, try to resume a session from the refresh cookie.
    provideAppInitializer(() => firstValueFrom(inject(AuthService).restore())),
    // Every export tells the server which screen, format and how many rows (never the contents), for the audit log.
    provideAppInitializer(() => {
      const http = inject(HttpClient);
      setExportRecorder((screen, format, rows) => http.post('/api/v1/audit-exports', { screen, format, rows }).subscribe({ error: () => undefined }));
    }),
  ],
};
