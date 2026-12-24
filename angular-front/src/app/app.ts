import { Component, inject, signal } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthSessionService } from './services/auth-session';

@Component({
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  selector: 'app-root',
  styleUrl: './app.css',
  templateUrl: './app.html',
})
export class App {
  protected readonly title = signal('angular-front');
  public readonly authSession = inject(AuthSessionService);

  login(): void {
    void this.authSession.login();
  }

  logout(): void {
    void this.authSession.logout();
  }
}
