import { Injectable, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { catchError, map, Observable, of, tap } from 'rxjs';
import { environment } from '../../environments/environment';
import { UserInfo } from './models';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly base = environment.apiUrl;

  readonly user = signal<UserInfo | null>(null);
  private checked = false;

  ensureSession(): Observable<boolean> {
    if (this.user()) {
      return of(true);
    }
    if (this.checked) {
      return of(false);
    }
    return this.http.get<UserInfo>(`${this.base}/auth/me`).pipe(
      tap(u => {
        this.user.set(u);
        this.checked = true;
      }),
      map(() => true),
      catchError(() => {
        this.user.set(null);
        this.checked = true;
        return of(false);
      })
    );
  }

  login(email: string, password: string): Observable<UserInfo> {
    return this.http.post<UserInfo>(`${this.base}/auth/login`, { email, password }).pipe(
      tap(u => {
        this.user.set(u);
        this.checked = true;
      })
    );
  }

  logout(): Observable<void> {
    return this.http.post<void>(`${this.base}/auth/logout`, {}).pipe(
      tap(() => {
        this.user.set(null);
        this.checked = true;
      })
    );
  }
}
