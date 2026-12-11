import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { AuthService } from './auth.service';
import { ApplicationApiService, ApplicationResponse } from './application-api.service';

@Component({
  selector: 'app-root',
  imports: [FormsModule],
  templateUrl: './portal.component.html'
})
export class PortalComponent implements OnInit {
  private readonly auth = inject(AuthService);
  private readonly api = inject(ApplicationApiService);

  // The two records match the current Flyway seed; no dataset GET endpoint exists yet.
  readonly datasets = [
    { id: 'LAB-2025', name: 'Laboratorieresultater 2025', source: 'regional-lab' },
    { id: 'MED-2025', name: 'Medicinrecepter 2025', source: 'prescription-register' }
  ];

  // Signals notify Angular when asynchronous operations change the UI.
  readonly health = signal('Kontrollerer');
  readonly authReady = signal(false);
  readonly signedIn = signal(false);
  readonly researcher = signal(false);
  readonly officer = signal(false);
  readonly username = signal('');
  readonly busy = signal(false);
  readonly error = signal('');
  readonly result = signal<ApplicationResponse | null>(null);
  datasetId = 'LAB-2025';
  purpose = '';

  // Load backend health and initialize authentication independently.
  async ngOnInit(): Promise<void> {
    void this.refreshHealth();
    try {
      const signedIn = await this.auth.initialize();
      this.signedIn.set(signedIn);
      this.username.set(this.auth.username());
      this.researcher.set(signedIn && this.auth.hasRole('researcher'));
      // Choose the officer view when the signed-in user has the officer role.
      this.officer.set(signedIn && this.auth.hasRole('case_officer'));
      this.authReady.set(true);
    } catch {
      this.error.set('Keycloak kunne ikke initialiseres. Kontrollér client og port 8181.');
    }
  }

  async refreshHealth(): Promise<void> {
    try {
      const response = await this.api.health();
      this.health.set(response.status === 'UP' ? 'UP' : 'DOWN');
    } catch {
      this.health.set('Ikke tilgængelig');
    }
  }

  async login(): Promise<void> {
    try {
      await this.auth.login();
    } catch {
      this.error.set('Login kunne ikke startes.');
    }
  }

  async logout(): Promise<void> {
    try {
      await this.auth.logout();
    } catch {
      this.error.set('Logout mislykkedes. Prøv igen.');
    }
  }

  selectDataset(id: string): void {
    this.datasetId = id;
  }

  // Prevent a second click while the first request is in flight.
  async submit(): Promise<void> {
    if (this.busy() || !this.signedIn() || !this.researcher() || this.officer()) {
      return;
    }
    const purpose = this.purpose.trim();
    if (!purpose || purpose.length > 1000) {
      this.error.set('Angiv et forskningsformål på 1–1000 tegn.');
      return;
    }

    this.busy.set(true);
    this.error.set('');
    this.result.set(null);
    try {
      const response = await this.api.submit({ datasetId: this.datasetId, purpose });
      // Only display a receipt returned by the real backend.
      this.result.set(response);
      this.purpose = '';
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status > 0) {
        this.error.set('API-kald fejlede (HTTP ' + error.status + '). Kontrollér før nyt forsøg.');
      } else {
        this.error.set('Ingen bekræftelse modtaget. Kontrollér login og database før nyt forsøg.');
      }
      // Never automatically retry a non-idempotent POST.
    } finally {
      this.busy.set(false);
    }
  }
}
