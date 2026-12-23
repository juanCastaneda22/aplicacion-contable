import { Component, NgZone, OnDestroy, OnInit, inject } from '@angular/core';
import { Router } from '@angular/router';
import { IonApp, IonRouterOutlet } from '@ionic/angular/standalone';
import { Subscription } from 'rxjs';
import { FinanceBridgeService } from './core/services/finance-bridge.service';
import { ThemeService } from './core/services/theme.service';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [IonApp, IonRouterOutlet],
  template: `
    <ion-app>
      <ion-router-outlet></ion-router-outlet>
    </ion-app>
  `,
})
export class AppComponent implements OnInit, OnDestroy {
  private readonly bridge = inject(FinanceBridgeService);
  private readonly theme = inject(ThemeService);
  private readonly router = inject(Router);
  private readonly ngZone = inject(NgZone);
  private sub?: Subscription;

  async ngOnInit(): Promise<void> {
    this.theme.initialize();
    await this.bridge.initialize();
    this.sub = this.bridge.openPendingEvent$.subscribe((eventId) => {
      this.ngZone.run(() => {
        void this.router.navigate(['/onboarding'], {
          queryParams: { pendingEventId: eventId },
        });
      });
    });

    const launchEventId = await this.bridge.consumePendingLaunchEvent();
    if (launchEventId) {
      await this.router.navigate(['/onboarding'], {
        queryParams: { pendingEventId: launchEventId },
      });
    }
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
  }
}
