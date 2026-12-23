import { CommonModule } from '@angular/common';
import { Component, EventEmitter, Input, Output } from '@angular/core';
import { IonButton, IonIcon } from '@ionic/angular/standalone';

@Component({
  selector: 'app-empty-state',
  standalone: true,
  imports: [CommonModule, IonIcon, IonButton],
  template: `
    <div class="empty-state-box">
      <div class="icon-circle">
        <ion-icon [name]="icon"></ion-icon>
      </div>
      <h3>{{ title }}</h3>
      @if (description) {
        <p>{{ description }}</p>
      }
      @if (actionLabel) {
        <ion-button fill="outline" size="small" (click)="actionClick.emit()">
          {{ actionLabel }}
        </ion-button>
      }
    </div>
  `,
  styles: [
    `
      .empty-state-box {
        display: flex;
        flex-direction: column;
        align-items: center;
        text-align: center;
        padding: 28px 20px;
        gap: 8px;
      }
      .icon-circle {
        width: 56px;
        height: 56px;
        border-radius: 50%;
        background: var(--app-surface-subtle);
        display: flex;
        align-items: center;
        justify-content: center;
        margin-bottom: 4px;
      }
      .icon-circle ion-icon {
        font-size: 26px;
        color: var(--app-text-secondary);
      }
      h3 {
        margin: 0;
        font-size: 15px;
        font-weight: 600;
        color: var(--ion-text-color);
      }
      p {
        margin: 0;
        font-size: 13px;
        line-height: 1.45;
        color: var(--app-text-secondary);
        max-width: 280px;
      }
      ion-button {
        margin-top: 8px;
      }
    `,
  ],
})
export class EmptyStateComponent {
  @Input({ required: true }) icon!: string;
  @Input({ required: true }) title!: string;
  @Input() description?: string;
  @Input() actionLabel?: string;
  @Output() actionClick = new EventEmitter<void>();
}
