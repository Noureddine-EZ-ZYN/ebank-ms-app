import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthSessionService } from '../services/auth-session';

@Component({
  selector: 'app-forbidden',
  imports: [RouterLink],
  template: `
    <div class="container py-5">
      <div class="alert alert-warning" role="alert">
        <h4 class="alert-heading"><i class="bi bi-shield-lock me-2"></i>Accès refusé</h4>
        <p class="mb-3">
          Votre compte ne dispose pas des droits nécessaires pour accéder à cette page.
        </p>
        <a class="btn btn-outline-primary btn-sm" [routerLink]="homeRoute()">Retour à mon espace</a>
      </div>
    </div>
  `,
})
export class Forbidden {
  private readonly authSession = inject(AuthSessionService);

  homeRoute(): string {
    return this.authSession.homeRoute();
  }
}
