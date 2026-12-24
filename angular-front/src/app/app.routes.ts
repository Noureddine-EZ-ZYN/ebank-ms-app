import { Routes } from '@angular/router';
import {Accounts} from './accounts/accounts';
import {AdvisorDashboard} from './advisor-dashboard/advisor-dashboard';
import {BotUi} from './bot-ui/bot-ui';
import {Credits} from './credits/credits';
import {Customers} from './customers/customers';
import {Notifications} from './notifications/notifications';
import {TelegramLink} from './telegram-link/telegram-link';

export const routes: Routes = [
  {path:"customers" , component : Customers},
  {path:"accounts" , component : Accounts},
  {path:"credits" , component : Credits},
  {path:"notifications" , component : Notifications},
  {path:"advisor" , component : AdvisorDashboard},
  {path:"telegram" , component : TelegramLink},
  {path:"bot" , component : BotUi}
];
