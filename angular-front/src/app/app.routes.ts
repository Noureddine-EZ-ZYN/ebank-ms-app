import { Routes } from '@angular/router';
import {Accounts} from './accounts/accounts';
import {BotUi} from './bot-ui/bot-ui';
import {Credits} from './credits/credits';
import {TelegramLink} from './telegram-link/telegram-link';

export const routes: Routes = [
  {path:"accounts" , component : Accounts},
  {path:"credits" , component : Credits},
  {path:"telegram" , component : TelegramLink},
  {path:"bot" , component : BotUi}
];
