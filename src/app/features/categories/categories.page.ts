import { CommonModule } from '@angular/common';
import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  AlertController,
  IonButton,
  IonButtons,
  IonContent,
  IonFab,
  IonFabButton,
  IonHeader,
  IonIcon,
  IonInput,
  IonItem,
  IonLabel,
  IonList,
  IonModal,
  IonSegment,
  IonSegmentButton,
  IonTitle,
  IonToolbar,
  ToastController,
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
  trashOutline,
  trendingUpOutline,
  walletOutline,
} from 'ionicons/icons';
import { Subscription } from 'rxjs';
import { Category, CategoryType } from '../../core/models/finance.models';
import { FinanceBridgeService } from '../../core/services/finance-bridge.service';
import { EmptyStateComponent } from '../../shared/components/empty-state.component';
import {
  SheetPickerModalComponent,
  SheetPickerOption,
} from '../../shared/components/sheet-picker-modal.component';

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
    EmptyStateComponent,
    SheetPickerModalComponent,
    IonHeader,
    IonToolbar,
    IonTitle,
    IonButtons,
    IonButton,
    IonIcon,
    IonContent,
    IonFab,
    IonFabButton,
    IonSegment,
    IonSegmentButton,
    IonLabel,
    IonList,
    IonItem,
    IonModal,
    IonInput,
  ],
  template: `
    <ion-header>
      <ion-toolbar>
        <ion-title>Categorías</ion-title>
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
      <ion-fab slot="fixed" vertical="bottom" horizontal="end">
        <ion-fab-button
          color="primary"
          (click)="openCreate()"
          aria-label="Crear nueva categoría"
          data-testid="add-category-btn"
        >
          <ion-icon name="add-outline"></ion-icon>
        </ion-fab-button>
      </ion-fab>
      <div class="page-wrap">
        <div class="grouped-card">
          @if (categories().length === 0) {
            <app-empty-state
              icon="pricetag-outline"
              title="Sin categorías para mostrar"
              description="Crea tu primera categoría para organizar tus movimientos."
              actionLabel="Nueva categoría"
              (actionClick)="openCreate()"
            ></app-empty-state>
          } @else {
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
          }
        </div>
      </div>

      <ion-modal [isOpen]="modalOpen()" [canDismiss]="canDismissModal" (didDismiss)="modalOpen.set(false)">
        <ng-template>
          <ion-header>
            <ion-toolbar>
              <ion-title>
                {{ editingId() ? 'Editar categoría' : (formType === 'INCOME' ? 'Nueva categoría de ingreso' : 'Nueva categoría de gasto') }}
              </ion-title>
              <ion-buttons slot="end">
                <ion-button fill="clear" (click)="requestCloseModal()" aria-label="Cerrar">
                  <ion-icon slot="icon-only" name="close-outline"></ion-icon>
                </ion-button>
              </ion-buttons>
            </ion-toolbar>
          </ion-header>
          <ion-content class="ion-padding">
            @if (!editingId()) {
              <ion-segment
                class="type-segment"
                [value]="formType"
                (ionChange)="formType = $event.detail.value === 'INCOME' ? 'INCOME' : 'EXPENSE'"
              >
                <ion-segment-button value="EXPENSE">
                  <ion-label>Gasto</ion-label>
                </ion-segment-button>
                <ion-segment-button value="INCOME">
                  <ion-label>Ingreso</ion-label>
                </ion-segment-button>
              </ion-segment>
            }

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
                <ion-item button [detail]="true" (click)="iconPickerOpen.set(true)">
                  <div
                    class="picker-preview-chip"
                    [style.background]="formColor + '20'"
                    [style.color]="formColor"
                    slot="start"
                  >
                    <ion-icon [name]="formIcon"></ion-icon>
                  </div>
                  <ion-label>
                    <p>Icono</p>
                    <h3>{{ selectedIconLabel() }}</h3>
                  </ion-label>
                </ion-item>
                <ion-item button [detail]="true" (click)="colorPickerOpen.set(true)">
                  <span class="color-swatch" [style.background]="formColor" slot="start"></span>
                  <ion-label>
                    <p>Color</p>
                    <h3>{{ selectedColorLabel() }}</h3>
                  </ion-label>
                </ion-item>
              </ion-list>
            </div>
            @if (formError()) {
              <p class="error-text">{{ formError() }}</p>
            }
            <ion-button expand="block" class="ion-margin-top" [disabled]="saving()" (click)="saveCategory()">
              {{ saving() ? 'Guardando...' : 'Guardar categoría' }}
            </ion-button>
            @if (editingId() && !editingIsSystem()) {
              <ion-button
                expand="block"
                fill="outline"
                color="danger"
                class="ion-margin-top"
                [disabled]="saving()"
                (click)="confirmDeleteCategory()"
                data-testid="delete-category-btn"
              >
                <ion-icon slot="start" name="trash-outline"></ion-icon>
                Eliminar categoría
              </ion-button>
            }
          </ion-content>
        </ng-template>
      </ion-modal>

      <app-sheet-picker-modal
        [isOpen]="iconPickerOpen()"
        title="Seleccionar icono"
        [options]="iconPickerOptions()"
        [selectedValue]="formIcon"
        (selected)="formIcon = $event"
        (dismissed)="iconPickerOpen.set(false)"
      ></app-sheet-picker-modal>

      <app-sheet-picker-modal
        [isOpen]="colorPickerOpen()"
        title="Seleccionar color"
        [options]="colorPickerOptions"
        [selectedValue]="formColor"
        (selected)="formColor = $event"
        (dismissed)="colorPickerOpen.set(false)"
      ></app-sheet-picker-modal>
    </ion-content>
  `,
  styles: [
    `
      .page-wrap {
        max-width: 600px;
        margin: 0 auto;
        padding-bottom: 88px;
      }
      .type-segment {
        margin-bottom: 12px;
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
      .picker-preview-chip {
        width: 32px;
        height: 32px;
        border-radius: 10px;
        display: flex;
        align-items: center;
        justify-content: center;
        font-size: 17px;
        flex-shrink: 0;
      }
      .color-swatch {
        width: 24px;
        height: 24px;
        border-radius: 50%;
        flex-shrink: 0;
        border: 1px solid rgba(0, 0, 0, 0.08);
      }
    `,
  ],
})
export class CategoriesPage implements OnInit, OnDestroy {
  private readonly bridge = inject(FinanceBridgeService);
  private readonly alertCtrl = inject(AlertController);
  private readonly toastCtrl = inject(ToastController);
  private sub?: Subscription;
  private initialFormSnapshot = '';

  readonly selectedType = signal<CategoryType>('EXPENSE');
  readonly categories = signal<Category[]>([]);
  readonly modalOpen = signal(false);
  readonly saving = signal(false);
  readonly editingId = signal<string | null>(null);
  readonly editingIsSystem = signal<boolean>(false);
  readonly formError = signal<string | null>(null);
  readonly iconPickerOpen = signal(false);
  readonly colorPickerOpen = signal(false);

  readonly iconOptions = ICON_OPTIONS;
  readonly colorOptions = COLOR_OPTIONS;
  readonly colorPickerOptions: SheetPickerOption[] = COLOR_OPTIONS.map((opt) => ({
    value: opt.value,
    label: opt.label,
    badgeText: '●',
    color: opt.value,
  }));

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
      trashOutline,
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

  iconPickerOptions(): SheetPickerOption[] {
    return ICON_OPTIONS.map((opt) => ({
      value: opt.value,
      label: opt.label,
      icon: opt.value,
      color: this.formColor,
    }));
  }

  selectedIconLabel(): string {
    return ICON_OPTIONS.find((o) => o.value === this.formIcon)?.label ?? this.formIcon;
  }

  selectedColorLabel(): string {
    return COLOR_OPTIONS.find((o) => o.value === this.formColor)?.label ?? this.formColor;
  }

  isFormDirty(): boolean {
    return this.formSnapshot() !== this.initialFormSnapshot;
  }

  readonly canDismissModal = async (_data?: unknown, role?: string): Promise<boolean> => {
    if (role === 'saved' || !this.isFormDirty()) return true;
    const alert = await this.alertCtrl.create({
      header: '¿Descartar cambios?',
      message: 'Tienes cambios sin guardar en esta categoría.',
      buttons: [
        { text: 'Seguir editando', role: 'cancel' },
        { text: 'Descartar', role: 'destructive' },
      ],
    });
    await alert.present();
    const res = await alert.onDidDismiss();
    return res.role === 'destructive';
  };

  async requestCloseModal(): Promise<void> {
    if (await this.canDismissModal()) {
      this.modalOpen.set(false);
    }
  }

  openCreate(): void {
    this.editingId.set(null);
    this.editingIsSystem.set(false);
    this.formName = '';
    this.formType = this.selectedType();
    this.formIcon = 'pricetag-outline';
    this.formColor = '#2563eb';
    this.formError.set(null);
    this.initialFormSnapshot = this.formSnapshot();
    this.modalOpen.set(true);
  }

  openEdit(cat: Category): void {
    this.editingId.set(cat.id);
    this.editingIsSystem.set(cat.isSystem);
    this.formName = cat.name;
    this.formType = cat.type;
    this.formIcon = cat.icon;
    this.formColor = cat.color;
    this.formError.set(null);
    this.initialFormSnapshot = this.formSnapshot();
    this.modalOpen.set(true);
  }

  async confirmDeleteCategory(): Promise<void> {
    const id = this.editingId();
    if (!id || this.editingIsSystem() || this.saving()) return;
    const alert = await this.alertCtrl.create({
      header: 'Eliminar categoría',
      message: `¿Eliminar "${this.formName}"? Solo se permite cuando no tiene movimientos asociados.`,
      buttons: [
        { text: 'Cancelar', role: 'cancel' },
        {
          text: 'Eliminar',
          role: 'destructive',
          handler: () => {
            void this.performDeleteCategory(id);
          },
        },
      ],
    });
    await alert.present();
  }

  private async performDeleteCategory(id: string): Promise<void> {
    try {
      this.saving.set(true);
      this.formError.set(null);
      await this.bridge.deleteCategory(id);
      this.initialFormSnapshot = this.formSnapshot();
      this.modalOpen.set(false);
      await this.loadCategories();
      const toast = await this.toastCtrl.create({
        message: 'Categoría eliminada',
        duration: 2400,
        color: 'success',
      });
      await toast.present();
    } catch (err) {
      this.formError.set(err instanceof Error ? err.message : 'No se pudo eliminar la categoría');
    } finally {
      this.saving.set(false);
    }
  }

  async saveCategory(): Promise<void> {
    if (this.saving()) return;
    try {
      this.saving.set(true);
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
      this.initialFormSnapshot = this.formSnapshot();
      this.modalOpen.set(false);
      await this.loadCategories();
      const toast = await this.toastCtrl.create({
        message: id ? 'Categoría actualizada' : 'Categoría creada',
        duration: 2400,
        color: 'success',
      });
      await toast.present();
    } catch (err) {
      this.formError.set(err instanceof Error ? err.message : 'Error guardando la categoría');
    } finally {
      this.saving.set(false);
    }
  }

  private formSnapshot(): string {
    return JSON.stringify({
      name: this.formName,
      type: this.formType,
      icon: this.formIcon,
      color: this.formColor,
    });
  }
}
