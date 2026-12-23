import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { IntegrationStatus, NotificationAccessStatus } from '../models/finance.models';
import { FinanceBridgeWeb } from '../plugins/finance-bridge.plugin';
import { FINANCE_BRIDGE_TOKEN, FinanceBridgeService } from './finance-bridge.service';

describe('FinanceBridgeService', () => {
  let mockBridge: FinanceBridgeWeb;
  let accessResponse: NotificationAccessStatus;
  let integrationResponse: IntegrationStatus;
  let transactionsChangedCb: (() => void) | null;
  let backPressedCb: (() => void) | null;
  let openPendingEventCb: ((data: { eventId: string }) => void) | null;

  beforeEach(() => {
    accessResponse = { granted: true, connected: true };
    integrationResponse = {
      banks: [
        { code: 'NEQUI', name: 'Nequi', enabled: true, packageVerified: false, validationStatus: 'PENDING_SAMPLES' },
        { code: 'NU', name: 'Nu', enabled: true, packageVerified: false, validationStatus: 'PENDING_SAMPLES' },
        { code: 'CAJA_SOCIAL', name: 'Banco Caja Social', enabled: true, packageVerified: false, validationStatus: 'PENDING_SAMPLES' },
      ],
    };
    transactionsChangedCb = null;
    backPressedCb = null;
    openPendingEventCb = null;

    mockBridge = new FinanceBridgeWeb();
    vi.spyOn(mockBridge, 'getNotificationAccessStatus').mockImplementation(async () => accessResponse);
    vi.spyOn(mockBridge, 'getIntegrationStatus').mockImplementation(async () => integrationResponse);
    vi.spyOn(mockBridge, 'setEnabledBanks').mockImplementation(async ({ banks }) => {
      integrationResponse = {
        banks: integrationResponse.banks.map((b) => ({ ...b, enabled: banks.includes(b.code) })),
      };
      return integrationResponse;
    });
    vi.spyOn(mockBridge, 'addListener').mockImplementation(async (event, listener) => {
      if (event === 'transactionsChanged') {
        transactionsChangedCb = () => (listener as (data: unknown) => void)({});
      } else if (event === 'backPressed') {
        backPressedCb = () => (listener as (data: unknown) => void)({});
      } else if (event === 'openPendingEvent') {
        openPendingEventCb = (data) => (listener as (data: { eventId: string }) => void)(data);
      }
      return { remove: async () => {} };
    });

    TestBed.configureTestingModule({
      providers: [
        FinanceBridgeService,
        { provide: FINANCE_BRIDGE_TOKEN, useValue: mockBridge },
      ],
    });
  });

  it('loads access status and bank integrations on initialize', async () => {
    const service = TestBed.inject(FinanceBridgeService);
    await service.initialize();

    expect(service.accessStatus()).toEqual({ granted: true, connected: true });
    expect(service.integrationStatus().banks).toHaveLength(3);
    expect(service.permissionWarning()).toBe(false);
  });

  it('flags warning when notification permission is revoked', async () => {
    const service = TestBed.inject(FinanceBridgeService);
    await service.initialize();

    accessResponse = { granted: false, connected: false };
    await service.refreshStatus();

    expect(service.accessStatus().granted).toBe(false);
    expect(service.permissionWarning()).toBe(true);
  });

  it('toggles bank selection via FinanceBridge plugin', async () => {
    const service = TestBed.inject(FinanceBridgeService);
    await service.initialize();

    const nequi = service.integrationStatus().banks[0];
    await service.toggleBank(nequi);

    expect(mockBridge.setEnabledBanks).toHaveBeenCalledWith({
      banks: ['NU', 'CAJA_SOCIAL'],
    });
    expect(service.integrationStatus().banks[0].enabled).toBe(false);
  });

  it('emits transactionsChanged$ when native event fires', async () => {
    const service = TestBed.inject(FinanceBridgeService);
    const received = vi.fn();
    service.transactionsChanged$.subscribe(received);

    await service.initialize();
    transactionsChangedCb?.();

    expect(received).toHaveBeenCalledTimes(1);
  });

  it('emits backPressed$ when native event fires', async () => {
    const service = TestBed.inject(FinanceBridgeService);
    const received = vi.fn();
    service.backPressed$.subscribe(received);

    await service.initialize();
    backPressedCb?.();

    expect(received).toHaveBeenCalledTimes(1);
  });

  it('emits openPendingEvent$ when native event fires', async () => {
    const service = TestBed.inject(FinanceBridgeService);
    const received = vi.fn();
    service.openPendingEvent$.subscribe(received);

    await service.initialize();
    openPendingEventCb?.({ eventId: 'evt-123' });

    expect(received).toHaveBeenCalledWith('evt-123');
  });

  it('delegates moveAppToBackground to FinanceBridge plugin', async () => {
    const service = TestBed.inject(FinanceBridgeService);
    const spy = vi.spyOn(mockBridge, 'moveAppToBackground').mockResolvedValue({ ok: true });

    const res = await service.moveAppToBackground();

    expect(spy).toHaveBeenCalledTimes(1);
    expect(res).toEqual({ ok: true });
  });
});
