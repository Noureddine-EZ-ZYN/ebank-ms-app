import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, from, switchMap, throwError } from 'rxjs';
import { AuthSessionService, GATEWAY_URL } from './auth-session';

export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const authSession = inject(AuthSessionService);

  if (!req.url.startsWith(GATEWAY_URL) || !authSession.isAuthenticated()) {
    return next(req);
  }

  return from(authSession.getValidToken()).pipe(
    switchMap((token) => {
      if (!token) {
        return next(req);
      }
      const authorized = req.clone({
        setHeaders: { Authorization: `Bearer ${token}` },
      });
      return next(authorized);
    }),
    catchError((error: unknown) => {
      if (error instanceof HttpErrorResponse && error.status === 401) {
        void authSession.login();
      }
      return throwError(() => error);
    })
  );
};
