import { TestBed } from '@angular/core/testing';
import { fakeEcharts } from '../../../testing/echarts';
import { provideAppTesting } from '../../../testing/app-testing';
import { FakeAuth, FakeMarketStatusStore, provideFakeAuth, provideFakeMarketStatusStore } from '../../../testing/fakes';
import { monthPerformance, monthlyPerformance } from '../../../testing/fixtures';
import { expectRequest, flush, flushNetworkError, settle, verifyNoOutstandingRequests } from '../../../testing/http';
import { DisplayCurrency, RealEstateFilter } from '../../core/stores';
import { MonthlyPage } from './monthly.page';

vi.mock('echarts/core', async () => (await import('../../../testing/echarts')).echartsCoreModule());

const URL_CAD = '/api/overview/monthly?currency=CAD';

describe('MonthlyPage', () => {
  let auth: FakeAuth;
  let market: FakeMarketStatusStore;

  beforeEach(() => {
    fakeEcharts.reset();
    localStorage.clear();
    auth = new FakeAuth();
    market = new FakeMarketStatusStore();
    TestBed.configureTestingModule({
      providers: [
        provideAppTesting({ routes: [{ path: '**', children: [] }] }),
        provideFakeAuth(auth),
        provideFakeMarketStatusStore(market),
      ],
    });
  });

  afterEach(() => {
    verifyNoOutstandingRequests();
    localStorage.clear();
  });

  const text = (el: Element | null) => el?.textContent?.replace(/\s+/g, ' ').trim() ?? '';

  async function open(): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(MonthlyPage);
    await settle();
    return fixture.nativeElement as HTMLElement;
  }

  async function create(data = monthlyPerformance()): Promise<HTMLElement> {
    const el = await open();
    await flush('GET', URL_CAD, data);
    return el;
  }

  const facts = (el: HTMLElement) => Array.from(el.querySelectorAll('dl.facts > div')).map(text);
  const monthsShown = (el: HTMLElement) => Array.from(el.querySelectorAll('tbody td:first-child')).map(text);

  it('shows a loading message until the months arrive', async () => {
    const el = await open();
    expect(text(el)).toContain('Loading your months…');
    expectRequest('GET', URL_CAD).flush(monthlyPerformance());
  });

  it('puts the advice above every figure', async () => {
    const el = await create();
    const advice = el.querySelector('app-monthly-advice')!;

    expect(text(advice)).toContain('is not a good idea');
    expect(text(advice)).toContain('1 of your 2 finished months ended down');
    for (const figure of [
      el.querySelector('dl.facts')!,
      el.querySelector('app-monthly-chart')!,
      el.querySelector('table')!,
    ]) {
      expect(advice.compareDocumentPosition(figure) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    }
  });

  it('sums up the running month, the whole stretch and the best and worst finished months', async () => {
    const el = await create();
    expect(facts(el)).toEqual([
      'Oct 2026 so far+$100.00+1.00%',
      'Since Aug 10, 2026+5.00%',
      'Best month, Aug 2026+5.00%',
      'Worst month, Sep 2026−2.00%',
    ]);
  });

  it('names no best or worst month until two are finished', async () => {
    const one = monthlyPerformance().months.slice(1);
    const el = await create(monthlyPerformance({ months: one }));
    expect(facts(el)).toHaveLength(2);
    expect(monthsShown(el)).toEqual(['Oct 2026 so far', 'Sep 2026']);
  });

  it('lists the newest month first and sorts by any column', async () => {
    const el = await create();
    expect(monthsShown(el)).toEqual(['Oct 2026 so far', 'Sep 2026', 'Aug 2026 from Aug 10']);

    const headers = Array.from(el.querySelectorAll<HTMLElement>('th'));
    const first = async (label: string) => {
      headers.find((th) => th.textContent === label)!.click();
      await settle();
      return monthsShown(el)[0];
    };
    expect(await first('Month')).toBe('Aug 2026 from Aug 10');
    expect(await first('Start value')).toBe('Oct 2026 so far');
    expect(await first('Money added')).toBe('Aug 2026 from Aug 10');
    expect(await first('Income')).toBe('Aug 2026 from Aug 10');
    expect(await first('End value')).toBe('Oct 2026 so far');
    expect(await first('Gain')).toBe('Aug 2026 from Aug 10');
    expect(await first('Return')).toBe('Aug 2026 from Aug 10');
  });

  it('shows a dash for the return of a month in which nothing was held', async () => {
    const el = await create(
      monthlyPerformance({
        months: [monthPerformance({ gain: 0, gainPercent: null }), monthPerformance({ month: '2026-11-01' })],
      }),
    );
    expect(text(el.querySelector('tbody tr:last-child td:last-child'))).toBe('—');
    expect(facts(el)).toHaveLength(2);
  });

  it('explains when the months start if nothing was bought yet, and still gives the advice', async () => {
    const el = await create(monthlyPerformance({ months: [], totalPercent: null }));
    expect(text(el)).toContain('Nothing to measure yet');
    expect(el.querySelector('app-monthly-advice')).not.toBeNull();
    expect(el.querySelector('table')).toBeNull();
  });

  it('asks again in another currency and without real estate, keeping the old figures meanwhile', async () => {
    const el = await create();

    el.querySelector<HTMLButtonElement>('mat-slide-toggle button')!.click();
    await settle();
    expect(TestBed.inject(RealEstateFilter).include()).toBe(false);
    expect(el.querySelector('header')?.classList).toContain('refreshing');
    expect(monthsShown(el)).toHaveLength(3);
    await flush('GET', `${URL_CAD}&excludeRealEstate=true`, monthlyPerformance());
    expect(text(el.querySelector('h1'))).toBe('Monthly performance without real estate');

    const usd = Array.from(el.querySelectorAll<HTMLButtonElement>('app-currency-switch button')).find(
      (b) => b.textContent?.trim() === 'USD',
    )!;
    usd.click();
    await settle();
    expect(TestBed.inject(DisplayCurrency).value()).toBe('USD');
    await flush(
      'GET',
      '/api/overview/monthly?currency=USD&excludeRealEstate=true',
      monthlyPerformance({ currency: 'USD' }),
    );
    expect(facts(el)[0]).toContain('US$100.00');
  });

  it('reloads when new prices arrive', async () => {
    const el = await create();
    market.pricesVersion.set(1);
    await settle();
    await flush('GET', URL_CAD, monthlyPerformance({ months: [monthPerformance()] }));
    expect(monthsShown(el)).toHaveLength(1);
  });

  it('offers to try again when the months did not load', async () => {
    const el = await open();
    flushNetworkError(expectRequest('GET', URL_CAD));
    await settle();
    expect(text(el)).toContain('Monthly performance did not load');

    el.querySelector('button')!.click();
    await settle();
    await flush('GET', URL_CAD, monthlyPerformance());
    expect(text(el.querySelector('h1'))).toBe('Monthly performance');
  });

  it('asks for nothing and points to the account page while gains are hidden', async () => {
    auth.hideGains.set(true);
    const el = await open();
    expect(text(el)).toContain('Gains and losses are hidden');
    expect(el.querySelector('a')?.getAttribute('href')).toBe('/account');
  });
});
