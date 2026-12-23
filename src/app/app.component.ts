import { Component, NgZone, OnDestroy, OnInit, inject } from '@angular/core';
import { Router } from '@angular/router';
import { IonApp, IonRouterOutlet, NavController } from '@ionic/angular/standalone';
import { Subscription } from 'rxjs';
import { BackNavigationService } from './core/services/back-navigation.service';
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
  private readonly backNav = inject(BackNavigationService);
  private readonly theme = inject(ThemeService);
  private readonly router = inject(Router);
  private readonly navCtrl = inject(NavController);
  private readonly ngZone = inject(NgZone);
  private sub?: Subscription;

  async ngOnInit(): Promise<void> {
    this.theme.initialize();
    this.backNav.initialize();
    this.sub = this.bridge.openPendingEvent$.subscribe((eventId) => {
      this.ngZone.run(() => {
        const currentUrl = this.router.url.split('?')[0];
        const queryParams: Record<string, string> = { pendingEventId: eventId };
        if (currentUrl.startsWith('/tabs/')) {
          queryParams['returnTo'] = currentUrl;
        }
        void this.router.navigate(['/onboarding'], { queryParams });
      });
    });

    await this.bridge.initialize();

    const launchEventId = await this.bridge.consumePendingLaunchEvent();
    if (launchEventId) {
      await this.navCtrl.navigateRoot(['/tabs/dashboard'], { animated: false });
      await this.router.navigate(['/onboarding'], {
        queryParams: { pendingEventId: launchEventId, returnTo: '/tabs/dashboard' },
      });
    }
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
    this.backNav.destroy();
  }
}
