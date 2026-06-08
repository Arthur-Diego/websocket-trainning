import { bootstrapApplication } from '@angular/platform-browser';
import { AppComponent } from './app/app.component';
import { appConfig } from './app/app.config';

// Inicializa a aplicação Angular como standalone (sem NgModule raiz).
// Bootstraps the Angular application as standalone (no root NgModule).
bootstrapApplication(AppComponent, appConfig)
  .catch((err) => console.error(err));
