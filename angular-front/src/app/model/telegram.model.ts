export interface TelegramLinkStatus {
  customerId: number;
  customerName: string;
  customerEmail: string;
  linked: boolean;
  telegramChatId: number | null;
  telegramUsername: string | null;
  telegramDisplayName: string | null;
  linkCode: string | null;
  codeExpiresAt: string | null;
  linkedAt: string | null;
}

export interface TelegramBotInfo {
  configured: boolean;
  botUsername: string;
}
