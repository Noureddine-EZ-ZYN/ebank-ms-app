import {Component, inject} from '@angular/core';
import {FormsModule} from '@angular/forms';
import {HttpClient} from '@angular/common/http';
import {Observable, of} from 'rxjs';
import {catchError} from 'rxjs/operators';
import {AsyncPipe} from '@angular/common';
import {MarkdownComponent} from 'ngx-markdown';
import {LoadingService} from '../services/loading';

@Component({
  imports: [
    FormsModule,
    AsyncPipe,
    MarkdownComponent
  ],
  selector: 'app-bot-ui',
  styleUrl: './bot-ui.css',
  templateUrl: './bot-ui.html',
})
export class BotUi {
  query: string = '';
  http = inject(HttpClient);
  response$!: Observable<string>;
  errorMessage: string | null = null;
  public loadingService = inject(LoadingService);

  protected askAgent() {
    if (!this.query || !this.query.trim()) return;
    this.errorMessage = null;
    this.response$ = this.http.get(`http://localhost:9999/EBANK-BOT/chat?query=${encodeURIComponent(this.query)}`, {
      responseType: 'text'
    }).pipe(
      catchError(err => {
        this.errorMessage = err.error || err.message || 'Erreur lors de la communication avec le serveur';
        return of('');
      })
    );
  }
}
