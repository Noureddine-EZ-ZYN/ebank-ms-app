import { Routes } from '@angular/router';
import { Accounts } from './accounts/accounts';
import { AdvisorDashboard } from './advisor-dashboard/advisor-dashboard';
import { BotUi } from './bot-ui/bot-ui';
import { Credits } from './credits/credits';
import { Customers } from './customers/customers';
import { Forbidden } from './forbidden/forbidden';
import { Notifications } from './notifications/notifications';
import { TelegramLink } from './telegram-link/telegram-link';
import { authGuard, homeRedirectGuard, roleGuard } from './guards/auth.guard';

export const routes: Routes = [
  { path: '', canActivate: [homeRedirectGuard], children: [] },
  { path: 'forbidden', component: Forbidden },
  { path: 'customers', component: Customers, canActivate: [authGuard, roleGuard('CONSEILLER')] },
  { path: 'accounts', component: Accounts, canActivate: [authGuard, roleGuard('CONSEILLER')] },
  { path: 'credits', component: Credits, canActivate: [authGuard, roleGuard('CLIENT')] },
  { path: 'notifications', component: Notifications, canActivate: [authGuard] },
  {
    path: 'advisor',
    component: AdvisorDashboard,
    canActivate: [authGuard, roleGuard('CONSEILLER')],
  },
  { path: 'telegram', component: TelegramLink, canActivate: [authGuard, roleGuard('CLIENT')] },
  { path: 'bot', component: BotUi, canActivate: [authGuard] },
  { path: '**', redirectTo: '' },
];
