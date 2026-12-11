import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { AuthService } from './auth.service';
import { ApplicationApiService, ApplicationDetails, ApplicationList,
  ApplicationResponse, DatasetResponse } from './application-api.service';

@Component({
  selector: 'app-root',
  imports: [FormsModule],
  templateUrl: './portal.component.html'
})
export class PortalComponent implements OnInit {
  private readonly auth = inject(AuthService);
  private readonly api = inject(ApplicationApiService);

  readonly health = signal('Kontrollerer');
  readonly authReady = signal(false);
  readonly signedIn = signal(false);
  readonly researcher = signal(false);
  readonly officer = signal(false);
  readonly username = signal('');
  readonly datasets = signal<DatasetResponse[] | null>(null);
  readonly own = signal<ApplicationList | null>(null);
  readonly queue = signal<ApplicationList | null>(null);
  readonly loading = signal(false);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly loadError = signal('');
  readonly result = signal<ApplicationResponse | null>(null);
  readonly selected = signal<ApplicationDetails | null>(null);
  readonly uncertain = signal(false);
  datasetId = '';
  purpose = '';
  periodFrom = '';
  periodTo = '';
  reason = '';
  validUntil = '';

  async ngOnInit(): Promise<void> {
    void this.refreshHealth();
    try {
      const signedIn = await this.auth.initialize();
      this.signedIn.set(signedIn);
      this.username.set(this.auth.username());
      this.researcher.set(signedIn && this.auth.hasRole('researcher'));
      this.officer.set(signedIn && this.auth.hasRole('case_officer'));
      this.authReady.set(true);
      await this.refresh();
    } catch {
      this.error.set('Keycloak kunne ikke initialiseres. Kontrollér client og port 8181.');
    }
  }

  // Keep failed or unloaded data separate from a genuinely empty result.
  async refresh(): Promise<void> {
    if (!this.signedIn() || this.loading()) return;
    this.loading.set(true);
    this.loadError.set('');
    this.datasets.set(null);
    this.own.set(null);
    this.queue.set(null);
    try {
      if (this.researcher() || this.officer()) {
        const datasets = await this.api.datasets();
        this.datasets.set(datasets);
        if (!datasets.some(dataset => dataset.id === this.datasetId)) {
          this.datasetId = datasets[0]?.id ?? '';
        }
      }
      if (this.researcher()) this.own.set(await this.api.ownApplications());
      if (this.officer()) {
        const queue = await this.api.queue();
        this.queue.set(queue);
        const selected = this.selected();
        if (selected && !queue.items.some(application => application.id === selected.id)) {
          this.selected.set(null);
        }
      }
    } catch {
      this.loadError.set('Data kunne ikke hentes. Kontrollér login og API, og vælg Opdatér.');
    } finally {
      this.loading.set(false);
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

  // Calendar inputs represent midnight UTC; the end date is exclusive.
  private utcDate(value: string): string {
    return value + 'T00:00:00Z';
  }

  formatStatus(status: string): string {
    if (status === 'SUBMITTED') return 'Afventer behandling';
    if (status === 'APPROVED') return 'Godkendt';
    if (status === 'REJECTED') return 'Afvist';
    return status;
  }

  private showFailure(error: unknown): void {
    if (error instanceof HttpErrorResponse && error.status >= 400 && error.status < 500) {
      this.error.set('API afviste kaldet (HTTP ' + error.status + '). Kontrollér data og adgang.');
    } else {
      this.uncertain.set(true);
      this.error.set('Ingen sikker kvittering. Opdatér listen og kontrollér resultatet, før du forsøger igen.');
    }
  }

  // Never retry a write automatically. A successful receipt survives a failed refresh.
  async submit(): Promise<void> {
    if (this.busy() || this.loading() || this.uncertain() || !this.researcher()) return;
    const purpose = this.purpose.trim();
    if (!this.datasets()?.some(dataset => dataset.id === this.datasetId)
        || !purpose || purpose.length > 1000 || !this.periodFrom || !this.periodTo
        || this.periodFrom >= this.periodTo) {
      this.error.set('Vælg datasæt, udfyld formål og angiv en gyldig periode.');
      return;
    }
    this.busy.set(true);
    this.error.set('');
    this.result.set(null);
    try {
      const response = await this.api.submit({
        datasetId: this.datasetId, purpose,
        periodFrom: this.utcDate(this.periodFrom), periodTo: this.utcDate(this.periodTo)
      });
      this.result.set(response);
      this.purpose = '';
      await this.refresh();
    } catch (error) {
      this.showFailure(error);
    } finally {
      this.busy.set(false);
    }
  }

  selectApplication(application: ApplicationDetails): void {
    this.selected.set(application);
    this.reason = '';
    this.validUntil = application.periodTo ? new Date(application.periodTo).toISOString().slice(0, 10) : '';
  }

  async decide(decision: 'APPROVED' | 'REJECTED'): Promise<void> {
    const application = this.selected();
    if (!application || !this.officer() || this.busy() || this.loading() || this.uncertain()) return;
    const reason = this.reason.trim();
    const expiry = this.validUntil ? this.utcDate(this.validUntil) : null;
    if (!reason || reason.length > 1000) {
      this.error.set('Angiv en begrundelse på 1–1000 tegn.');
      return;
    }
    if (decision === 'APPROVED' && (!expiry || !application.periodFrom || !application.periodTo
        || Date.parse(expiry) <= Math.max(Date.now(), Date.parse(application.periodFrom))
        || Date.parse(expiry) > Date.parse(application.periodTo))) {
      this.error.set('Godkendelse kræver en fremtidig udløbsdato inden for den ansøgte periode.');
      return;
    }
    this.busy.set(true);
    this.error.set('');
    this.result.set(null);
    try {
      const response = await this.api.decide(application.id, {
        decision, reason, validUntil: decision === 'APPROVED' ? expiry : null
      });
      this.result.set(response);
      this.selected.set(null);
      await this.refresh();
    } catch (error) {
      this.showFailure(error);
      if (error instanceof HttpErrorResponse && error.status === 409) await this.refresh();
    } finally {
      this.busy.set(false);
    }
  }

  // Require an explicit acknowledgement after inspecting the refreshed lists.
  acknowledgeUncertainty(): void {
    this.uncertain.set(false);
    this.error.set('');
  }
}
