import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';

/** Signed in, and not stuck on a temporary password. */
export const authGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  if (!auth.isAuthenticated()) {
    return router.createUrlTree(['/login']);
  }
  return auth.mustChangePassword() ? router.createUrlTree(['/change-password']) : true;
};

/** Needs one permission; anyone without it is sent to the dashboard (the server still refuses them regardless). */
export const permissionGuard = (permission: string): CanActivateFn => () => {
  const router = inject(Router);
  return inject(AuthService).hasPermission(permission) ? true : router.createUrlTree(['/dashboard']);
};

/** Only for signed-out visitors (the login page). */
export const guestGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  if (!auth.isAuthenticated()) {
    return true;
  }
  return router.createUrlTree([auth.mustChangePassword() ? '/change-password' : '/dashboard']);
};

/** The forced password-change page needs a session but must stay reachable while the flag is set. */
export const sessionGuard: CanActivateFn = () => {
  const router = inject(Router);
  return inject(AuthService).isAuthenticated() ? true : router.createUrlTree(['/login']);
};
