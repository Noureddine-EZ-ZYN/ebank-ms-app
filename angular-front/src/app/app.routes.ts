import { Routes } from '@angular/router';
import {Accounts} from './accounts/accounts';
import {BotUi} from './bot-ui/bot-ui';
import {Credits} from './credits/credits';

export const routes: Routes = [
  {path:"accounts" , component : Accounts},
  {path:"credits" , component : Credits},
  {path:"bot" , component : BotUi}
];
