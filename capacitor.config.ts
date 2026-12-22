import type { CapacitorConfig } from '@capacitor/cli';

const config: CapacitorConfig = {
  appId: 'com.personalfinance.app',
  appName: 'Personal Finance',
  webDir: 'www',
  android: {
    allowMixedContent: false,
    backgroundColor: '#f4f5f8',
  },
};

export default config;
