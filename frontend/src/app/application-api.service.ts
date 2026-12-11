import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { firstValueFrom } from 'rxjs';
import { AuthService } from './auth.service';

// These interfaces match the Java records, including nullable legacy dates.
export interface DatasetResponse {
  id: string;
  name: string;
  spoke: string;
}

export interface ApplicationRequest {
  datasetId: string;
  purpose: string;
  periodFrom: string;
  periodTo: string;
}

export interface ApplicationResponse {
  id: string;
  status: string;
}

export interface ApplicationDetails extends ApplicationResponse {
  datasetId: string;
  researcherSub: string;
  purpose: string;
  periodFrom: string | null;
  periodTo: string | null;
  validUntil: string | null;
  createdAt: string;
  decidedAt: string | null;
  decisionReason: string | null;
}

export interface ApplicationList {
  items: ApplicationDetails[];
  limit: number;
  truncated: boolean;
}

export interface DecisionRequest {
  decision: 'APPROVED' | 'REJECTED';
  reason: string;
  validUntil: string | null;
}

@Injectable({ providedIn: 'root' })
export class ApplicationApiService {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);

  health(): Promise<{ status: string }> {
    return firstValueFrom(this.http.get<{ status: string }>('/actuator/health', { timeout: 10000 }));
  }

  // Refresh the access token for every authorized request.
  private async options() {
    const token = await this.auth.accessToken();
    return { headers: { Authorization: 'Bearer ' + token }, timeout: 15000 };
  }

  async datasets(): Promise<DatasetResponse[]> {
    return firstValueFrom(this.http.get<DatasetResponse[]>('/datasets', await this.options()));
  }

  async ownApplications(): Promise<ApplicationList> {
    return firstValueFrom(this.http.get<ApplicationList>('/applications', await this.options()));
  }

  async queue(): Promise<ApplicationList> {
    return firstValueFrom(this.http.get<ApplicationList>('/applications/queue', await this.options()));
  }

  // Identity comes from the JWT, never a caller-supplied researcher or officer ID.
  async submit(request: ApplicationRequest): Promise<ApplicationResponse> {
    return firstValueFrom(this.http.post<ApplicationResponse>('/applications', request, await this.options()));
  }

  async decide(id: string, request: DecisionRequest): Promise<ApplicationResponse> {
    const path = '/applications/' + encodeURIComponent(id) + '/decision';
    return firstValueFrom(this.http.post<ApplicationResponse>(path, request, await this.options()));
  }
}
