import { Component } from '@angular/core';
import {
  IonBadge,
  IonButton,
  IonCard,
  IonCardContent,
  IonCardHeader,
  IonCardTitle,
  IonContent,
  IonHeader,
  IonTitle,
  IonToolbar,
} from '@ionic/angular/standalone';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'app-dashboard',
  standalone: true,
  imports: [
    RouterLink,
    IonHeader,
    IonToolbar,
    IonTitle,
    IonContent,
    IonCard,
    IonCardHeader,
    IonCardTitle,
    IonCardContent,
    IonBadge,
    IonButton,
  ],
  template: `
    <ion-header>
      <ion-toolbar>
        <ion-title>Finanzas personales</ion-title>
      </ion-toolbar>
    </ion-header>

    <ion-content class="ion-padding">
      <ion-card>
        <ion-card-header>
          <ion-card-title>Modo manual activo (Fase 1)</ion-card-title>
        </ion-card-header>
        <ion-card-content>
          <p>
            El dashboard financiero completo, cuentas, categorías y movimientos con
            persistencia cifrada Room/SQLCipher se implementarán en la Fase 2.
          </p>
          <p class="ion-margin-top">
            <ion-badge color="warning">Saldo registrado no disponible aún</ion-badge>
          </p>
          <ion-button
            class="ion-margin-top"
            expand="block"
            fill="outline"
            routerLink="/onboarding"
          >
            Volver a configuración de notificaciones
          </ion-button>
        </ion-card-content>
      </ion-card>
    </ion-content>
  `,
})
export class DashboardPage {}
