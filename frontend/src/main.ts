import { bootstrapApplication } from '@angular/platform-browser';
import { provideHttpClient } from '@angular/common/http';
import { PortalComponent } from './app/portal.component';

// Start the standalone Angular application and register the HTTP client.
bootstrapApplication(PortalComponent, {
  providers: [provideHttpClient()]
}).catch(error => console.error('Angular startup failed', error));
