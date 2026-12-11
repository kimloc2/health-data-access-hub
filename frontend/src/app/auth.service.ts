import { Injectable } from '@angular/core';
import Keycloak from 'keycloak-js';

@Injectable({ providedIn: 'root' })
export class AuthService {
  // A public browser client never contains a client secret.
  private readonly keycloak = new Keycloak({
    // Match the issuer configured in the local Compose access-api.
    url: 'http://localhost:8180',
    realm: 'health-hub',
    clientId: 'hub-portal'
  });

  // Use authorization code flow with PKCE, not password grant.
  initialize(): Promise<boolean> {
    return this.keycloak.init({ pkceMethod: 'S256', checkLoginIframe: false });
  }

  // Credentials are entered only on the Keycloak login page.
  login(): Promise<void> {
    return this.keycloak.login({ redirectUri: window.location.origin + '/' });
  }

  // End the Keycloak session and return to the portal.
  logout(): Promise<void> {
    return this.keycloak.logout({ redirectUri: window.location.origin + '/' });
  }

  username(): string {
    return this.keycloak.tokenParsed?.preferred_username ?? '';
  }

  hasRole(role: string): boolean {
    return this.keycloak.hasRealmRole(role);
  }

  // Refresh if the token will expire soon. Keep tokens in memory only.
  async accessToken(): Promise<string> {
    await this.keycloak.updateToken(30);
    const token = this.keycloak.token;
    if (!token) {
      throw new Error('No access token');
    }
    return token;
  }
}
