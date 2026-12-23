import { Injectable, signal } from '@angular/core';

const STORAGE_KEY = 'pf_theme_dark';

@Injectable({ providedIn: 'root' })
export class ThemeService {
  readonly isDark = signal<boolean>(false);

  constructor() {
    this.initialize();
  }

  initialize(): void {
    const stored = this.readStoredPreference();
    const dark = stored !== null ? stored : this.prefersSystemDark();
    this.apply(dark, false);
  }

  toggle(): void {
    this.setDark(!this.isDark());
  }

  setDark(dark: boolean): void {
    this.apply(dark, true);
  }

  private apply(dark: boolean, persist: boolean): void {
    this.isDark.set(dark);
    if (typeof document !== 'undefined') {
      document.documentElement.classList.toggle('ion-palette-dark', dark);
    }
    if (persist && typeof localStorage !== 'undefined') {
      try {
        localStorage.setItem(STORAGE_KEY, dark ? '1' : '0');
      } catch {
        // Ignore storage errors (private browsing / restricted quota).
      }
    }
  }

  private readStoredPreference(): boolean | null {
    if (typeof localStorage === 'undefined') return null;
    try {
      const value = localStorage.getItem(STORAGE_KEY);
      if (value === '1') return true;
      if (value === '0') return false;
      return null;
    } catch {
      return null;
    }
  }

  private prefersSystemDark(): boolean {
    if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') {
      return false;
    }
    return window.matchMedia('(prefers-color-scheme: dark)').matches;
  }
}
