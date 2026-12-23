import { Component } from '@angular/core';
import {
  IonIcon,
  IonLabel,
  IonTabBar,
  IonTabButton,
  IonTabs,
} from '@ionic/angular/standalone';
import { addIcons } from 'ionicons';
import {
  ellipsisHorizontalOutline,
  listOutline,
  pieChartOutline,
  pricetagsOutline,
  walletOutline,
} from 'ionicons/icons';

@Component({
  selector: 'app-tabs',
  standalone: true,
  imports: [IonTabs, IonTabBar, IonTabButton, IonIcon, IonLabel],
  template: `
    <ion-tabs>
      <ion-tab-bar slot="bottom">
        <ion-tab-button tab="dashboard">
          <ion-icon name="pie-chart-outline"></ion-icon>
          <ion-label>Resumen</ion-label>
        </ion-tab-button>
        <ion-tab-button tab="accounts">
          <ion-icon name="wallet-outline"></ion-icon>
          <ion-label>Cuentas</ion-label>
        </ion-tab-button>
        <ion-tab-button tab="transactions">
          <ion-icon name="list-outline"></ion-icon>
          <ion-label>Movimientos</ion-label>
        </ion-tab-button>
        <ion-tab-button tab="categories">
          <ion-icon name="pricetags-outline"></ion-icon>
          <ion-label>Categorías</ion-label>
        </ion-tab-button>
        <ion-tab-button tab="settings">
          <ion-icon name="ellipsis-horizontal-outline"></ion-icon>
          <ion-label>Más</ion-label>
        </ion-tab-button>
      </ion-tab-bar>
    </ion-tabs>
  `,
})
export class TabsPage {
  constructor() {
    addIcons({ pieChartOutline, walletOutline, listOutline, pricetagsOutline, ellipsisHorizontalOutline });
  }
}
