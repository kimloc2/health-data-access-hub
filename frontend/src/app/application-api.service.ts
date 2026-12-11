import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { firstValueFrom } from 'rxjs';
import { AuthService } from './auth.service';

// Match the actual Java request and response contracts.
export interface ApplicationRequest {
  datasetId: string;
  purpose: string;
}

export interface ApplicationResponse {
  id: string;
  status: string;
}

@Injectable({ providedIn: 'root' })
export class ApplicationApiService {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);

  // The local Angular proxy forwards this request to Spring Boot.
  health(): Promise<{ status: string }> {
    return firstValueFrom(this.http.get<{ status: string }>('/actuator/health', { timeout: 10000 }));
  }

  // Send only dataset and purpose. Java derives identity from the JWT.
  async submit(request: ApplicationRequest): Promise<ApplicationResponse> {
    const token = await this.auth.accessToken();
    return firstValueFrom(this.http.post<ApplicationResponse>('/applications', request, {
      headers: { Authorization: 'Bearer ' + token },
      timeout: 15000
    }));
  }
}
