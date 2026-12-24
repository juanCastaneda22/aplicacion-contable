import { Injectable, NgZone, OnDestroy, inject } from '@angular/core';
import { Router } from '@angular/router';
import {
  ActionSheetController,
  AlertController,
  ModalController,
  NavController,
  PopoverController,
  ToastController,
} from '@ionic/angular/standalone';
import { Subscription } from 'rxjs';
import { FinanceBridgeService } from './finance-bridge.service';

const DASHBOARD_PATH = '/tabs/dashboard';
const EXIT_WINDOW_MS = 2000;

const ROUTE_DEFAULT_BACK: Record<string, string> = {
  '/transfers': '/tabs/settings',
  '/imports': '/tabs/settings',
  '/reconciliation': '/tabs/settings',
  '/onboarding': DASHBOARD_PATH,
  '/pending': DASHBOARD_PATH,
};

@Injectable({ providedIn: 'root' })
export class BackNavigationService implements OnDestroy {
  private readonly bridge = inject(FinanceBridgeService);
  private readonly router = inject(Router);
  private readonly navCtrl = inject(NavController);
  private readonly ngZone = inject(NgZone);
  private readonly alertCtrl = inject(AlertController);
  private readonly actionSheetCtrl = inject(ActionSheetController);
  private readonly popoverCtrl = inject(PopoverController);
  private readonly modalCtrl = inject(ModalController);
  private readonly toastCtrl = inject(ToastController);

  private sub?: Subscription;
  private handling = false;
  private lastBackPressAt = 0;
  private exitToast: HTMLIonToastElement | null = null;

  initialize(): void {
    if (this.sub) return;
    this.sub = this.bridge.backPressed$.subscribe(() => {
      this.ngZone.run(() => {
        void this.handleBackPress();
      });
    });
  }

  ngOnDestroy(): void {
    this.destroy();
  }

  destroy(): void {
    this.sub?.unsubscribe();
    this.sub = undefined;
  }

  async handleBackPress(): Promise<void> {
    // Priority 1: Always allow dismissing topmost transient overlay even if a modal
    // dirty-guard alert is currently awaiting resolution.
    if (await this.dismissTopSystemOverlay()) {
      this.lastBackPressAt = 0;
      return;
    }

    if (this.handling) return;
    this.handling = true;
    try {
      // Priority 2: Dismiss topmost modal or nested sheet picker modal.
      const topModal = await this.modalCtrl.getTop();
      if (topModal) {
        this.lastBackPressAt = 0;
        await topModal.dismiss(undefined, 'cancel');
        return;
      }

      const urlTree = this.router.parseUrl(this.router.url);
      const segments = urlTree.root.children['primary']?.segments.map((s) => s.path) ?? [];
      const currentPath = '/' + segments.join('/');
      const returnTo = this.extractSafeReturnTo(urlTree.queryParams['returnTo']);

      // Priority 3: Subpages outside /tabs/.
      if (!currentPath.startsWith('/tabs/')) {
        this.lastBackPressAt = 0;
        if (returnTo) {
          await this.navCtrl.navigateBack(returnTo, { replaceUrl: true });
          return;
        }
        const popped = await this.navCtrl.pop();
        if (popped) return;

        const defaultTarget = ROUTE_DEFAULT_BACK[currentPath] ?? DASHBOARD_PATH;
        await this.navCtrl.navigateBack(defaultTarget, { replaceUrl: true });
        return;
      }

      // Priority 4: Non-dashboard tab returns to dashboard.
      if (currentPath !== DASHBOARD_PATH && currentPath !== '/tabs') {
        this.lastBackPressAt = 0;
        await this.navCtrl.navigateBack(DASHBOARD_PATH, { replaceUrl: true });
        return;
      }

      // Priority 5: Dashboard root — double-back within 2000ms moves app to background.
      const now = Date.now();
      if (now - this.lastBackPressAt < EXIT_WINDOW_MS) {
        this.lastBackPressAt = 0;
        if (this.exitToast) {
          await this.exitToast.dismiss().catch(() => {});
          this.exitToast = null;
        }
        await this.bridge.moveAppToBackground();
        return;
      }

      this.lastBackPressAt = now;
      const toast = await this.toastCtrl.create({
        message: 'Desliza atrás de nuevo para salir',
        duration: EXIT_WINDOW_MS,
        position: 'bottom',
      });
      this.exitToast = toast;
      toast.onDidDismiss().then(() => {
        if (this.exitToast === toast) {
          this.exitToast = null;
        }
      });
      await toast.present();
    } finally {
      this.handling = false;
    }
  }

  private async dismissTopSystemOverlay(): Promise<boolean> {
    const [topAlert, topActionSheet, topPopover] = await Promise.all([
      this.alertCtrl.getTop(),
      this.actionSheetCtrl.getTop(),
      this.popoverCtrl.getTop(),
    ]);

    const candidates = [topAlert, topActionSheet, topPopover].filter(
      (el): el is NonNullable<typeof el> => Boolean(el),
    );
    if (candidates.length === 0) return false;

    const topmost = candidates.reduce((best, current) => {
      const bestIdx = (best as unknown as { overlayIndex?: number }).overlayIndex ?? 0;
      const currentIdx = (current as unknown as { overlayIndex?: number }).overlayIndex ?? 0;
      return currentIdx >= bestIdx ? current : best;
    });

    await topmost.dismiss(undefined, 'cancel');
    return true;
  }

  private extractSafeReturnTo(raw: unknown): string | null {
    if (typeof raw !== 'string') return null;
    const trimmed = raw.trim();
    if (!trimmed.startsWith('/') || trimmed.startsWith('//')) return null;
    return trimmed;
  }
}
