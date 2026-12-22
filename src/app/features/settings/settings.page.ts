import { CommonModule } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import {
  IonBadge,
  IonContent,
  IonHeader,
  IonIcon,
  IonItem,
  IonLabel,
  IonList,
  IonListHeader,
  IonNote,
  IonTitle,
  IonToolbar,
} from '@ionic/angular/standalone';
import { addIcons } from 'ionicons';
import {
  checkmarkDoneOutline,
  cloudUploadOutline,
  notificationsOutline,
  swapHorizontalOutline,
} from 'ionicons/icons';
import { ClassificationRule } from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';

@Component({
  selector: 'app-settings',
  standalone: true,
  imports: [
    CommonModule,
    RouterLink,
    IonHeader,
    IonToolbar,
    IonTitle,
    IonContent,
    IonList,
    IonListHeader,
    IonItem,
    IonIcon,
    IonLabel,
    IonNote,
    IonBadge,
  ],
  template: `
    <ion-header>
      <ion-toolbar>
        <ion-title>Automatización y ajustes</ion-title>
      </ion-toolbar>
    </ion-header>

    <ion-content class="ion-padding">
      <ion-list lines="full">
        <ion-list-header>
          <ion-label>Herramientas</ion-label>
        </ion-list-header>
        <ion-item button routerLink="/onboarding">
          <ion-icon slot="start" name="notifications-outline"></ion-icon>
          <ion-label>
            <h2>Acceso a notificaciones</h2>
            <p>Configuración de bancos y permisos Android</p>
          </ion-label>
        </ion-item>
        <ion-item button routerLink="/transfers">
          <ion-icon slot="start" name="swap-horizontal-outline"></ion-icon>
          <ion-label>
            <h2>Transferencias propias</h2>
            <p>Confirmar transferencias y pagos de tarjetas</p>
          </ion-label>
        </ion-item>
        <ion-item button routerLink="/imports">
          <ion-icon slot="start" name="cloud-upload-outline"></ion-icon>
          <ion-label>
            <h2>Importar extractos</h2>
            <p>CSV (activo), PDF bancarios y XLSX</p>
          </ion-label>
        </ion-item>
        <ion-item button routerLink="/reconciliation">
          <ion-icon slot="start" name="checkmark-done-outline"></ion-icon>
          <ion-label>
            <h2>Conciliación bancaria</h2>
            <p>Comparar saldo registrado frente a saldo real</p>
          </ion-label>
        </ion-item>
      </ion-list>

      <ion-list lines="full" class="ion-margin-top">
        <ion-list-header>
          <ion-label>Reglas de clasificación ({{ rules().length }})</ion-label>
        </ion-list-header>
        @for (rule of rules(); track rule.id) {
          <ion-item>
            <ion-label>
              <h3>{{ rule.pattern }}</h3>
              <ion-note>{{ rule.matchType }} · {{ rule.categoryId }}</ion-note>
            </ion-label>
            <ion-badge slot="end" color="light">P{{ rule.priority }}</ion-badge>
          </ion-item>
        }
      </ion-list>
    </ion-content>
  `,
})
export class SettingsPage implements OnInit {
  private readonly bridge = inject(FinanceBridgeService);
  readonly rules = signal<ClassificationRule[]>([]);

  constructor() {
    addIcons({
      notificationsOutline,
      swapHorizontalOutline,
      cloudUploadOutline,
      checkmarkDoneOutline,
    });
  }

  async ngOnInit(): Promise<void> {
    await this.bridge.initialize();
    this.rules.set(await this.bridge.getClassificationRules());
  }
}
