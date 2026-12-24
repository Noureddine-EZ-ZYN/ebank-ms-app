import { CanActivateFn, Router, UrlTree } from '@angular/router';
import { inject } from '@angular/core';
import { AuthSessionService } from '../services/auth-session';

export const authGuard: CanActivateFn = () => {
  const authSession = inject(AuthSessionService);
  if (authSession.isAuthenticated()) {
    return true;
  }
  void authSession.login();
  return false;
};

export const roleGuard = (requiredRole: string): CanActivateFn => {
  return (): boolean | UrlTree => {
    const authSession = inject(AuthSessionService);
    const router = inject(Router);

    if (!authSession.isAuthenticated()) {
      void authSession.login();
      return false;
    }

    if (authSession.hasRole(requiredRole)) {
      return true;
    }

    return router.parseUrl(authSession.homeRoute());
  };
};

export const homeRedirectGuard: CanActivateFn = (): UrlTree => {
  const authSession = inject(AuthSessionService);
  const router = inject(Router);

  if (!authSession.isAuthenticated()) {
    void authSession.login();
    return router.parseUrl('/forbidden');
  }

  return router.parseUrl(authSession.homeRoute());
};
