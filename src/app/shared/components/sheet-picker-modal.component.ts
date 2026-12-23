import { CommonModule } from '@angular/common';
import { Component, EventEmitter, Input, Output, ViewChild, computed, signal } from '@angular/core';
import {
  IonButton,
  IonButtons,
  IonContent,
  IonHeader,
  IonIcon,
  IonItem,
  IonLabel,
  IonList,
  IonModal,
  IonSearchbar,
  IonTitle,
  IonToolbar,
} from '@ionic/angular/standalone';
import { addIcons } from 'ionicons';
import { checkmarkOutline, closeOutline } from 'ionicons/icons';

export interface SheetPickerOption {
  value: string;
  label: string;
  subtitle?: string;
  icon?: string;
  color?: string;
  badgeText?: string;
  disabled?: boolean;
}

@Component({
  selector: 'app-sheet-picker-modal',
  standalone: true,
  imports: [
    CommonModule,
    IonModal,
    IonHeader,
    IonToolbar,
    IonTitle,
    IonButtons,
    IonButton,
    IonIcon,
    IonContent,
    IonSearchbar,
    IonList,
    IonItem,
    IonLabel,
  ],
  template: `
    <ion-modal
      class="sheet-picker"
      [isOpen]="isOpen"
      [breakpoints]="[0, 0.55, 0.85]"
      [initialBreakpoint]="0.55"
      handleBehavior="cycle"
      (didDismiss)="onDidDismiss()"
    >
      <ng-template>
        <ion-header>
          <ion-toolbar>
            <ion-title>{{ title }}</ion-title>
            <ion-buttons slot="end">
              <ion-button fill="clear" (click)="closeModal()" aria-label="Cerrar">
                <ion-icon slot="icon-only" name="close-outline"></ion-icon>
              </ion-button>
            </ion-buttons>
          </ion-toolbar>
          @if (options.length > 8) {
            <ion-toolbar>
              <ion-searchbar
                placeholder="Buscar..."
                (ionInput)="searchQuery.set($event.detail.value ?? '')"
              ></ion-searchbar>
            </ion-toolbar>
          }
        </ion-header>
        <ion-content class="ion-padding-horizontal">
          <ion-list lines="full">
            @for (opt of filteredOptions(); track opt.value) {
              <ion-item
                button
                [detail]="false"
                [disabled]="opt.disabled"
                (click)="onSelect(opt)"
                [class.selected]="opt.value === selectedValue"
              >
                @if (opt.badgeText) {
                  <div
                    class="picker-avatar"
                    [style.background]="opt.color || 'var(--ion-color-primary)'"
                    slot="start"
                  >
                    {{ opt.badgeText }}
                  </div>
                } @else if (opt.icon) {
                  <div
                    class="picker-icon"
                    [style.background]="opt.color ? opt.color + '20' : 'var(--app-surface-subtle)'"
                    [style.color]="opt.color || 'var(--app-text-secondary)'"
                    slot="start"
                  >
                    <ion-icon [name]="opt.icon"></ion-icon>
                  </div>
                }
                <ion-label>
                  <h3>{{ opt.label }}</h3>
                  @if (opt.subtitle) {
                    <p>{{ opt.subtitle }}</p>
                  }
                </ion-label>
                @if (opt.value === selectedValue) {
                  <ion-icon name="checkmark-outline" color="primary" slot="end"></ion-icon>
                }
              </ion-item>
            }
          </ion-list>
        </ion-content>
      </ng-template>
    </ion-modal>
  `,
  styles: [
    `
      .picker-icon,
      .picker-avatar {
        width: 36px;
        height: 36px;
        border-radius: 10px;
        display: flex;
        align-items: center;
        justify-content: center;
        flex-shrink: 0;
      }
      .picker-icon ion-icon {
        font-size: 18px;
      }
      .picker-avatar {
        color: #fff;
        font-weight: 700;
        font-size: 11px;
      }
      .selected h3 {
        color: var(--ion-color-primary);
      }
    `,
  ],
})
export class SheetPickerModalComponent {
  @ViewChild(IonModal) private modal?: IonModal;

  @Input() isOpen = false;
  @Input() title = 'Seleccionar';
  @Input() selectedValue = '';
  @Input() set options(value: SheetPickerOption[]) {
    this._options.set(value ?? []);
  }
  get options(): SheetPickerOption[] {
    return this._options();
  }

  @Output() selected = new EventEmitter<string>();
  @Output() dismissed = new EventEmitter<void>();

  private readonly _options = signal<SheetPickerOption[]>([]);
  readonly searchQuery = signal('');

  readonly filteredOptions = computed(() => {
    const q = this.searchQuery().trim().toLowerCase();
    const list = this._options();
    if (!q) return list;
    return list.filter(
      (o) => o.label.toLowerCase().includes(q) || (o.subtitle?.toLowerCase().includes(q) ?? false),
    );
  });

  constructor() {
    addIcons({ closeOutline, checkmarkOutline });
  }

  closeModal(): void {
    if (this.modal) {
      void this.modal.dismiss(undefined, 'cancel');
    } else {
      this.onDidDismiss();
    }
  }

  onDidDismiss(): void {
    this.searchQuery.set('');
    this.dismissed.emit();
  }

  onSelect(opt: SheetPickerOption): void {
    if (opt.disabled) return;
    this.searchQuery.set('');
    this.selected.emit(opt.value);
    if (this.modal) {
      void this.modal.dismiss(opt.value, 'select');
    } else {
      this.dismissed.emit();
    }
  }
}
