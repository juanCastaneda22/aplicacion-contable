import { CommonModule } from '@angular/common';
import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  IonButton,
  IonButtons,
  IonContent,
  IonHeader,
  IonIcon,
  IonInput,
  IonItem,
  IonLabel,
  IonList,
  IonModal,
  IonSegment,
  IonSegmentButton,
  IonSelect,
  IonSelectOption,
  IonTitle,
  IonToolbar,
} from '@ionic/angular/standalone';
import { addIcons } from 'ionicons';
import {
  addCircleOutline,
  addOutline,
  bagHandleOutline,
  carOutline,
  cashOutline,
  closeOutline,
  ellipsisHorizontalCircleOutline,
  flashOutline,
  gameControllerOutline,
  giftOutline,
  homeOutline,
  medkitOutline,
  pawOutline,
  pricetagOutline,
  repeatOutline,
  restaurantOutline,
  schoolOutline,
  storefrontOutline,
  trendingUpOutline,
  walletOutline,
} from 'ionicons/icons';
import { Subscription } from 'rxjs';
import { Category, CategoryType } from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';

const ICON_OPTIONS = [
  { value: 'pricetag-outline', label: 'Etiqueta' },
  { value: 'restaurant-outline', label: 'Alimentación' },
  { value: 'car-outline', label: 'Transporte' },
  { value: 'home-outline', label: 'Vivienda' },
  { value: 'flash-outline', label: 'Servicios' },
  { value: 'medkit-outline', label: 'Salud' },
  { value: 'school-outline', label: 'Educación' },
  { value: 'game-controller-outline', label: 'Entretenimiento' },
  { value: 'repeat-outline', label: 'Suscripciones' },
  { value: 'bag-handle-outline', label: 'Compras' },
  { value: 'paw-outline', label: 'Mascotas' },
  { value: 'cash-outline', label: 'Salario' },
  { value: 'trending-up-outline', label: 'Rendimientos' },
  { value: 'storefront-outline', label: 'Ventas' },
  { value: 'gift-outline', label: 'Regalos' },
  { value: 'wallet-outline', label: 'Billetera' },
];

const COLOR_OPTIONS = [
  { value: '#ea580c', label: 'Naranja' },
  { value: '#2563eb', label: 'Azul' },
  { value: '#15803d', label: 'Verde' },
  { value: '#7c3aed', label: 'Morado' },
  { value: '#dc2626', label: 'Rojo' },
  { value: '#0d9488', label: 'Turquesa' },
  { value: '#ca8a04', label: 'Ámbar' },
  { value: '#db2777', label: 'Rosa' },
  { value: '#4f46e5', label: 'Índigo' },
  { value: '#64748b', label: 'Gris' },
];

@Component({
  selector: 'app-categories',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    IonHeader,
    IonToolbar,
    IonTitle,
    IonButtons,
    IonButton,
    IonIcon,
    IonContent,
    IonSegment,
    IonSegmentButton,
    IonLabel,
    IonList,
    IonItem,
    IonModal,
    IonInput,
    IonSelect,
    IonSelectOption,
  ],
  template: `
    <ion-header>
      <ion-toolbar>
        <ion-title>Categorías</ion-title>
        <ion-buttons slot="end">
          <ion-button
            fill="solid"
            color="primary"
            size="small"
            class="new-pill-btn"
            (click)="openCreate()"
            data-testid="add-category-btn"
          >
            <ion-icon slot="start" name="add-outline"></ion-icon>
            Nueva
          </ion-button>
        </ion-buttons>
      </ion-toolbar>
      <ion-toolbar class="segment-toolbar">
        <ion-segment [value]="selectedType()" (ionChange)="onTypeChange($event.detail.value)">
          <ion-segment-button value="EXPENSE">
            <ion-label>Gastos</ion-label>
          </ion-segment-button>
          <ion-segment-button value="INCOME">
            <ion-label>Ingresos</ion-label>
          </ion-segment-button>
        </ion-segment>
      </ion-toolbar>
    </ion-header>

    <ion-content class="ion-padding">
      <div class="page-wrap">
        <div class="grouped-card">
          <ion-list lines="full">
            @for (cat of categories(); track cat.id) {
              <ion-item button [detail]="true" (click)="openEdit(cat)">
                <div
                  class="cat-icon"
                  [style.background]="cat.color + '20'"
                  [style.color]="cat.color"
                  slot="start"
                >
                  <ion-icon [name]="cat.icon"></ion-icon>
                </div>
                <ion-label>
                  <div class="cat-title-row">
                    <span>{{ cat.name }}</span>
                    @if (cat.isSystem) {
                      <span class="pill-badge">Base</span>
                    }
                  </div>
                </ion-label>
              </ion-item>
            }
          </ion-list>
        </div>
      </div>

      <ion-modal [isOpen]="modalOpen()" (didDismiss)="modalOpen.set(false)">
        <ng-template>
          <ion-header>
            <ion-toolbar>
              <ion-title>{{ editingId() ? 'Editar categoría' : 'Nueva categoría' }}</ion-title>
              <ion-buttons slot="end">
                <ion-button fill="clear" (click)="modalOpen.set(false)" aria-label="Cerrar">
                  <ion-icon slot="icon-only" name="close-outline"></ion-icon>
                </ion-button>
              </ion-buttons>
            </ion-toolbar>
          </ion-header>
          <ion-content class="ion-padding">
            <div class="preview-row">
              <div
                class="cat-icon lg"
                [style.background]="formColor + '20'"
                [style.color]="formColor"
              >
                <ion-icon [name]="formIcon"></ion-icon>
              </div>
              <span>{{ formName || 'Vista previa' }}</span>
            </div>

            <div class="grouped-card">
              <ion-list lines="full">
                <ion-item>
                  <ion-input
                    label="Nombre"
                    labelPlacement="stacked"
                    placeholder="Ej. Mascotas"
                    [(ngModel)]="formName"
                  ></ion-input>
                </ion-item>
                @if (!editingId()) {
                  <ion-item>
                    <ion-select label="Tipo" labelPlacement="stacked" okText="Aceptar" cancelText="Cancelar" [(ngModel)]="formType">
                      <ion-select-option value="EXPENSE">Gasto</ion-select-option>
                      <ion-select-option value="INCOME">Ingreso</ion-select-option>
                    </ion-select>
                  </ion-item>
                }
                <ion-item>
                  <ion-select label="Icono" labelPlacement="stacked" okText="Aceptar" cancelText="Cancelar" [(ngModel)]="formIcon">
                    @for (opt of iconOptions; track opt.value) {
                      <ion-select-option [value]="opt.value">{{ opt.label }}</ion-select-option>
                    }
                  </ion-select>
                </ion-item>
                <ion-item>
                  <ion-select label="Color" labelPlacement="stacked" okText="Aceptar" cancelText="Cancelar" [(ngModel)]="formColor">
                    @for (opt of colorOptions; track opt.value) {
                      <ion-select-option [value]="opt.value">{{ opt.label }}</ion-select-option>
                    }
                  </ion-select>
                </ion-item>
              </ion-list>
            </div>
            @if (formError()) {
              <p class="error-text">{{ formError() }}</p>
            }
            <ion-button expand="block" class="ion-margin-top" (click)="saveCategory()">
              Guardar categoría
            </ion-button>
          </ion-content>
        </ng-template>
      </ion-modal>
    </ion-content>
  `,
  styles: [
    `
      .page-wrap {
        max-width: 600px;
        margin: 0 auto;
        padding-bottom: 24px;
      }
      .new-pill-btn {
        --border-radius: 999px;
        min-height: 34px;
        font-size: 13px;
      }
      .segment-toolbar {
        --padding-start: 12px;
        --padding-end: 12px;
        --padding-bottom: 8px;
      }
      .cat-title-row {
        display: flex;
        align-items: center;
        gap: 8px;
        font-size: 14.5px;
        font-weight: 600;
      }
      .cat-icon {
        width: 38px;
        height: 38px;
        border-radius: 12px;
        display: flex;
        align-items: center;
        justify-content: center;
        font-size: 19px;
        flex-shrink: 0;
      }
      .cat-icon.lg {
        width: 48px;
        height: 48px;
        border-radius: 14px;
        font-size: 24px;
      }
      .preview-row {
        display: flex;
        align-items: center;
        gap: 12px;
        margin-bottom: 14px;
        padding: 12px 14px;
        background: var(--app-surface);
        border: 1px solid var(--app-border-subtle);
        border-radius: 16px;
        font-size: 15px;
        font-weight: 600;
      }
      .error-text {
        color: var(--app-expense);
        margin: 12px 4px 0;
        font-size: 13px;
      }
    `,
  ],
})
export class CategoriesPage implements OnInit, OnDestroy {
  private readonly bridge = inject(FinanceBridgeService);
  private sub?: Subscription;

  readonly selectedType = signal<CategoryType>('EXPENSE');
  readonly categories = signal<Category[]>([]);
  readonly modalOpen = signal(false);
  readonly editingId = signal<string | null>(null);
  readonly formError = signal<string | null>(null);

  readonly iconOptions = ICON_OPTIONS;
  readonly colorOptions = COLOR_OPTIONS;

  formName = '';
  formType: CategoryType = 'EXPENSE';
  formIcon = 'pricetag-outline';
  formColor = '#2563eb';

  constructor() {
    addIcons({
      addOutline,
      closeOutline,
      pricetagOutline,
      restaurantOutline,
      carOutline,
      homeOutline,
      flashOutline,
      medkitOutline,
      schoolOutline,
      gameControllerOutline,
      repeatOutline,
      bagHandleOutline,
      pawOutline,
      cashOutline,
      addCircleOutline,
      trendingUpOutline,
      storefrontOutline,
      giftOutline,
      walletOutline,
      ellipsisHorizontalCircleOutline,
    });
  }

  async ngOnInit(): Promise<void> {
    await this.bridge.initialize();
    this.sub = this.bridge.transactionsChanged$.subscribe(() => void this.loadCategories());
    await this.loadCategories();
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
  }

  async loadCategories(): Promise<void> {
    this.categories.set(await this.bridge.getCategories(this.selectedType()));
  }

  async onTypeChange(value: string | number | undefined): Promise<void> {
    const next: CategoryType = value === 'INCOME' ? 'INCOME' : 'EXPENSE';
    this.selectedType.set(next);
    await this.loadCategories();
  }

  openCreate(): void {
    this.editingId.set(null);
    this.formName = '';
    this.formType = this.selectedType();
    this.formIcon = 'pricetag-outline';
    this.formColor = '#2563eb';
    this.formError.set(null);
    this.modalOpen.set(true);
  }

  openEdit(cat: Category): void {
    this.editingId.set(cat.id);
    this.formName = cat.name;
    this.formType = cat.type;
    this.formIcon = cat.icon;
    this.formColor = cat.color;
    this.formError.set(null);
    this.modalOpen.set(true);
  }

  async saveCategory(): Promise<void> {
    try {
      this.formError.set(null);
      if (!this.formName.trim()) throw new Error('Ingresa un nombre para la categoría');

      const id = this.editingId();
      if (id) {
        await this.bridge.updateCategory({
          id,
          name: this.formName,
          icon: this.formIcon,
          color: this.formColor,
        });
      } else {
        await this.bridge.createCategory({
          name: this.formName,
          type: this.formType,
          icon: this.formIcon,
          color: this.formColor,
        });
      }
      this.modalOpen.set(false);
      await this.loadCategories();
    } catch (err) {
      this.formError.set(err instanceof Error ? err.message : 'Error guardando la categoría');
    }
  }
}
